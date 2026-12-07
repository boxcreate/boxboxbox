package com.f1tracker.ui.redesign.feed

import com.f1tracker.data.instagram.playsInApp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.instagram.InstagramCuration
import com.f1tracker.data.instagram.coverUrl
import com.f1tracker.data.instagram.isCarouselPost
import com.f1tracker.data.instagram.isVideo
import com.f1tracker.data.instagram.isVideoPost
import com.f1tracker.data.instagram.playableVideoUrl
import com.f1tracker.data.instagram.stillUrl
import com.f1tracker.data.models.InstagramMedia
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.WholeWordText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

/** Frame of every post's media on the Social page: Instagram's portrait feed ratio. */
private const val PostMediaAspect = 4f / 5f

/** Posts below the first visible one whose images are fetched ahead of scrolling. */
private const val ImagePrefetchCount = 4

/** Bytes of the next reel fetched ahead on the Social page, where reels start muted. */
private const val SocialVideoPrefetchBytes = 700_000L

/**
 * Social page of the feed: Instagram posts as cards in one vertical list.
 *
 * Each card shows the account, the media in a fixed 4:5 frame and the caption below it, so cards
 * keep their size while images load. The card closest to the middle of the screen is the active
 * one: its reel, or the video on the visible slide of a carousel, plays muted through one shared
 * [ReelPlayer]. Reels that Instagram does not let the app play keep their cover and open in
 * Instagram. Nothing plays while [isVisible] is false, which the feed sets when another tab or
 * the search overlay is in front. Images and the next reel are fetched ahead of scrolling.
 */
@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun SocialPage(
    posts: List<InstagramPost>,
    listState: LazyListState,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenInInstagram: (String) -> Unit,
    onOpenReels: (String) -> Unit,
    bottomPadding: Dp,
    isVisible: Boolean = true,
) {
    val context = LocalContext.current
    val reelPlayer = rememberReelPlayer()
    var muted by remember { mutableStateOf(true) }
    LaunchedEffect(muted) { reelPlayer.setMuted(muted) }
    LaunchedEffect(isVisible) { if (!isVisible) reelPlayer.stop() }

    val activeIndex by remember(listState) {
        derivedStateOf {
            if (listState.isScrollInProgress) return@derivedStateOf null
            val layout = listState.layoutInfo
            val centre = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - centre) }?.index
        }
    }
    // Keeps the last settled card active while the list scrolls, so playback does not flicker.
    var settledIndex by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(activeIndex) { activeIndex?.let { settledIndex = it } }

    val prefetched = remember { HashSet<String>() }
    LaunchedEffect(listState, posts) {
        if (posts.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collectLatest { first ->
                val upcoming = posts.drop(first + 1).take(ImagePrefetchCount)
                val images = upcoming.mapNotNull { it.coverUrl() }.filter { prefetched.add(it) }
                if (images.isNotEmpty()) prefetchImages(context, images)
                delay(400)
                upcoming.firstNotNullOfOrNull { post -> post.playableVideoUrl()?.takeIf { post.isVideoPost() } }
                    ?.let { ReelMediaCache.prefetch(context, it, SocialVideoPrefetchBytes) }
            }
    }

    var attempt by remember { mutableIntStateOf(0) }
    val timedOut = rememberLoadTimedOut(hasContent = posts.isNotEmpty(), attempt = attempt)
    val refreshState = rememberPullRefreshState(refreshing = isRefreshing, onRefresh = onRefresh)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pullRefresh(refreshState),
    ) {
        if (posts.isEmpty() && timedOut) {
            NoticeCard(
                message = "Instagram posts did not load. Check your connection and try again.",
                actionLabel = "Try again",
                onAction = {
                    attempt++
                    onRefresh()
                },
                modifier = Modifier.padding(top = PageTop),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding + 16.dp),
                verticalArrangement = Arrangement.spacedBy(CardStackGap),
                userScrollEnabled = posts.isNotEmpty(),
            ) {
                if (posts.isEmpty()) {
                    items(count = 2, key = { "social-skeleton-$it" }, contentType = { "skeleton" }) { SocialPostSkeleton() }
                } else {
                    itemsIndexed(posts, key = { _, post -> post.id }, contentType = { _, post -> post.media_type }) { index, post ->
                        SocialPostCard(
                            post = post,
                            active = isVisible && index == settledIndex,
                            reelPlayer = reelPlayer,
                            muted = muted,
                            onToggleMute = { muted = !muted },
                            onOpenReels = onOpenReels,
                            onOpenInInstagram = onOpenInInstagram,
                        )
                    }
                }
            }
        }
        PullRefreshIndicator(
            refreshing = isRefreshing,
            state = refreshState,
            modifier = Modifier.align(Alignment.TopCenter),
            backgroundColor = BoxTheme.colors.raised,
            contentColor = BoxTheme.colors.text,
        )
    }
}

/**
 * One Instagram post as a card led by its media in a 4:5 frame, with its badge, and the card
 * continuing beneath with the caption, then the account, the age and the counts beside a button
 * that opens the post in Instagram.
 */
@Composable
private fun SocialPostCard(
    post: InstagramPost,
    active: Boolean,
    reelPlayer: ReelPlayer,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onOpenReels: (String) -> Unit,
    onOpenInInstagram: (String) -> Unit,
) {
    val colors = BoxTheme.colors
    Column(
        modifier = Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(PostMediaAspect)
                .background(colors.tile),
        ) {
            when {
                post.isCarouselPost() && !post.children?.data.isNullOrEmpty() -> CarouselMedia(
                    post = post,
                    items = post.children!!.data,
                    active = active,
                    reelPlayer = reelPlayer,
                    muted = muted,
                    onToggleMute = onToggleMute,
                    onOpenReels = { onOpenReels(post.permalink) },
                )
                post.isVideoPost() -> ReelMedia(
                    post = post,
                    active = active,
                    reelPlayer = reelPlayer,
                    muted = muted,
                    onToggleMute = onToggleMute,
                    onOpenReels = { onOpenReels(post.permalink) },
                    onOpenInInstagram = { onOpenInInstagram(post.permalink) },
                )
                else -> ImageMedia(
                    post = post,
                    active = active,
                    reelPlayer = reelPlayer,
                    muted = muted,
                    onToggleMute = onToggleMute,
                )
            }
        }
        PostBody(post = post, onOpenInInstagram = { onOpenInInstagram(post.permalink) })
    }
}

/** The caption, cut at a whole word, over the account, the age and the counts. */
@Composable
private fun PostBody(post: InstagramPost, onOpenInInstagram: () -> Unit) {
    val colors = BoxTheme.colors
    val caption = post.caption?.trim().orEmpty()
    val details = listOf(
        relativeAge(post.timestamp),
        post.like_count.takeIf { it > 0 }?.let { "${compactCount(it)} ${if (it == 1) "like" else "likes"}" },
        post.comments_count.takeIf { it > 0 }?.let { "${compactCount(it)} ${if (it == 1) "comment" else "comments"}" },
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = if (caption.isNotEmpty()) 14.dp else 4.dp, bottom = 2.dp),
    ) {
        if (caption.isNotEmpty()) {
            WholeWordText(
                text = caption,
                style = BoxTheme.type.body.copy(fontSize = 15.sp, lineHeight = 21.sp),
                color = colors.text,
                maxLines = 3,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaMeta(source = post.handle(), details = details, modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(ButtonShape)
                    .clickable(role = Role.Button, onClickLabel = "Open in Instagram", onClick = onOpenInInstagram)
                    .semantics { contentDescription = "Open in Instagram" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Image post. An image with a soundtrack plays it through the shared player while active. */
@Composable
private fun ImageMedia(
    post: InstagramPost,
    active: Boolean,
    reelPlayer: ReelPlayer,
    muted: Boolean,
    onToggleMute: () -> Unit,
) {
    val audio = post.audio_url
    LaunchedEffect(active, audio) {
        if (!active) return@LaunchedEffect
        if (audio != null) reelPlayer.play(audio, muted) else reelPlayer.stop()
    }
    Box(Modifier.fillMaxSize()) {
        MediaImage(model = post.coverUrl(), modifier = Modifier.fillMaxSize())
        if (audio != null) {
            MuteButton(muted = muted, onClick = onToggleMute, modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

/**
 * Reel: the cover until the video's first frame is on screen, then the muted video. A tap opens
 * the reels player, which plays a reel without a video file through Instagram's embedded player.
 * Only a reel that cannot play in the app at all opens in Instagram.
 */
@Composable
private fun ReelMedia(
    post: InstagramPost,
    active: Boolean,
    reelPlayer: ReelPlayer,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onOpenReels: () -> Unit,
    onOpenInInstagram: () -> Unit,
) {
    val url = post.playableVideoUrl()
    val key = remember(url) { url?.let(InstagramCuration::cacheKey) }
    LaunchedEffect(active, url) {
        if (!active) return@LaunchedEffect
        if (url != null) reelPlayer.play(url, muted) else reelPlayer.stop()
    }
    val failed = key != null && reelPlayer.failedKey == key
    val previews = url != null && !failed
    val playable = previews || post.playsInApp()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                role = Role.Button,
                onClickLabel = if (playable) "Play reel" else "Watch on Instagram",
                onClick = if (playable) onOpenReels else onOpenInInstagram,
            ),
    ) {
        VideoLayer(
            cover = post.coverUrl(),
            videoKey = key.takeIf { previews },
            active = active,
            reelPlayer = reelPlayer,
        )
        MediaBadge(
            text = if (playable) "Reel" else "Watch on Instagram",
            icon = BoxIcons.Play,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
        )
        if (previews) {
            MuteButton(muted = muted, onClick = onToggleMute, modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

/**
 * Carousel: swipeable slides with a position badge and dots. A video slide plays while the card
 * is active and the slide is in view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CarouselMedia(
    post: InstagramPost,
    items: List<InstagramMedia>,
    active: Boolean,
    reelPlayer: ReelPlayer,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onOpenReels: () -> Unit,
) {
    val pagerState = rememberPagerState { items.size }
    val current = items.getOrNull(pagerState.settledPage)
    val currentVideo = current?.takeIf { it.isVideo() }?.media_url
    LaunchedEffect(active, currentVideo) {
        if (!active) return@LaunchedEffect
        if (currentVideo != null) reelPlayer.play(currentVideo, muted) else reelPlayer.stop()
    }
    val opensReels = post.playsInApp()
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            key = { items[it].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            val video = item.media_url?.takeIf { item.isVideo() }
            val key = remember(video) { video?.let(InstagramCuration::cacheKey) }
            val slideModifier = if (video != null && opensReels) {
                Modifier
                    .fillMaxSize()
                    .clickable(role = Role.Button, onClickLabel = "Play reel", onClick = onOpenReels)
            } else {
                Modifier.fillMaxSize()
            }
            Box(slideModifier) {
                VideoLayer(
                    cover = item.stillUrl(),
                    videoKey = key.takeIf { reelPlayer.failedKey != key },
                    active = active && page == pagerState.settledPage,
                    reelPlayer = reelPlayer,
                )
            }
        }
        if (items.size > 1) {
            MediaBadge(
                text = "${pagerState.currentPage + 1}/${items.size}",
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .semantics { contentDescription = "Slide ${pagerState.currentPage + 1} of ${items.size}" },
            )
            SlideDots(
                count = items.size,
                selected = pagerState.currentPage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            )
        }
        if (currentVideo != null) {
            MuteButton(muted = muted, onClick = onToggleMute, modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

/**
 * The video surface for [videoKey] while it is the active, loaded video, with the [cover] drawn
 * above it until the first frame is on screen.
 */
@Composable
private fun BoxScope.VideoLayer(
    cover: String?,
    videoKey: String?,
    active: Boolean,
    reelPlayer: ReelPlayer,
) {
    val showsVideo = active && videoKey != null && reelPlayer.loadedKey == videoKey
    if (showsVideo) {
        ReelSurface(reelPlayer = reelPlayer, crop = true, modifier = Modifier.matchParentSize())
    }
    if (!showsVideo || reelPlayer.firstFrameKey != videoKey) {
        MediaImage(model = cover, modifier = Modifier.matchParentSize())
    }
}

/** Sound toggle over media, with a 48dp touch target around a 34dp rounded square. */
@Composable
internal fun MuteButton(muted: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = if (muted) "Turn sound on" else "Turn sound off"
    Box(
        modifier = modifier
            .padding(4.dp)
            .size(48.dp)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BoxTheme.colors.ground.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                contentDescription = null,
                tint = BoxTheme.colors.text,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Position dots of a carousel on a dark backing. */
@Composable
internal fun SlideDots(count: Int, selected: Int, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.ground.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count.coerceAtMost(10)) { index ->
            Box(
                modifier = Modifier
                    .size(if (index == selected) 6.dp else 5.dp)
                    .clip(CircleShape)
                    .background(if (index == selected) colors.text else colors.textFaint),
            )
        }
    }
}

/** Skeleton of a [SocialPostCard] with the same 4:5 media frame, caption and meta line. */
@Composable
private fun SocialPostSkeleton() {
    Column(
        modifier = Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        SkeletonBlock(
            Modifier
                .fillMaxWidth()
                .aspectRatio(PostMediaAspect),
            shape = RectangleShape,
        )
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            TextBarSkeleton(0.92f, height = 13.dp)
            TextBarSkeleton(0.6f, height = 13.dp)
            Spacer(Modifier.height(8.dp))
            TextBarSkeleton(0.5f, height = 10.dp)
        }
    }
}

/** Count such as "980", "12.4K" or "1.2M". */
internal fun compactCount(count: Int): String = when {
    count >= 1_000_000 -> String.format(java.util.Locale.UK, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
    count >= 1_000 -> String.format(java.util.Locale.UK, "%.1fK", count / 1_000.0).replace(".0K", "K")
    else -> count.toString()
}
