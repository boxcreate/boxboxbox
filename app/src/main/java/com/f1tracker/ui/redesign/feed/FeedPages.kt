package com.f1tracker.ui.redesign.feed

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.f1tracker.data.models.F1Video
import com.f1tracker.data.models.NewsArticle
import com.f1tracker.data.models.Podcast
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.PlayButton
import com.f1tracker.ui.design.paddock.StoryCard
import com.f1tracker.ui.design.paddock.StoryCardSkeleton
import com.f1tracker.ui.design.paddock.StoryPhotoAspect
import com.f1tracker.ui.design.paddock.WholeWordText
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.design.paddock.tap
import com.f1tracker.util.NewsCategorizer
import com.f1tracker.util.NewsCategory
import kotlinx.coroutines.delay
import java.time.Instant

/*
 * Shared media atoms of the Feed and its News, Videos and Podcasts pages. Every page is a
 * LazyColumn that fills the pager, and cross-fades between a skeleton of its own layout, a notice
 * with a retry action and the loaded list.
 */

/** Time after which a page that is still empty shows the retry notice instead of its skeleton. */
internal const val FeedLoadTimeoutMs = 12_000L

/** Separator between the parts of a metadata line. */
private const val MetaSeparator = " · "

/** Loading phase of a feed page. */
internal enum class FeedPhase { Loading, Failed, Ready }

/** The phase of a page from whether it has content and whether loading has timed out. */
internal fun feedPhase(hasContent: Boolean, timedOut: Boolean): FeedPhase = when {
    hasContent -> FeedPhase.Ready
    timedOut -> FeedPhase.Failed
    else -> FeedPhase.Loading
}

/**
 * True once [FeedLoadTimeoutMs] has passed without content. A new [attempt] restarts the wait, so
 * a retry shows the skeleton again.
 */
@Composable
internal fun rememberLoadTimedOut(hasContent: Boolean, attempt: Int = 0): Boolean {
    var timedOut by remember { mutableStateOf(false) }
    LaunchedEffect(hasContent, attempt) {
        timedOut = false
        if (!hasContent) {
            delay(FeedLoadTimeoutMs)
            timedOut = true
        }
    }
    return timedOut
}

/**
 * Metadata line used under every feed item: the [source] in semi-bold, then the [details], all
 * separated by middle dots. Blank parts are skipped. [onMedia] uses the colours for text placed
 * over imagery.
 *
 * When the line does not fit its width it is shortened in steps rather than cut mid-word: ages
 * drop "ago", then shorten to "31m" or "7h", then counts such as likes or views are dropped from
 * the end, and last the details go so the source stands alone.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun MediaMeta(
    source: String?,
    details: List<String?> = emptyList(),
    modifier: Modifier = Modifier,
    onMedia: Boolean = false,
) {
    val colors = BoxTheme.colors
    val lead = source?.trim()?.takeIf { it.isNotEmpty() }
    val parts = details.mapNotNull { it?.trim()?.takeIf { part -> part.isNotEmpty() } }
    if (lead == null && parts.isEmpty()) return
    val primary = if (onMedia) colors.text else colors.text2
    val secondary = if (onMedia) colors.textOnMedia else colors.text3
    val style = BoxTheme.type.caption
    val measurer = rememberTextMeasurer()
    val build = { shown: List<String> ->
        buildAnnotatedString {
            if (lead != null) {
                withStyle(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)) { append(lead) }
            }
            shown.forEachIndexed { index, part ->
                if (lead != null || index > 0) append(MetaSeparator)
                append(part)
            }
        }
    }
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val text = remember(lead, parts, width, style, primary) {
            val steps = metaSteps(parts, keepOne = lead == null)
            if (width == Constraints.Infinity) return@remember build(steps.first())
            steps.asSequence()
                .map(build)
                .firstOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= width }
                ?: build(steps.last())
        }
        Text(
            text = text,
            style = style,
            color = secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val AgePattern = Regex("^(Just now|Now|Yesterday|\\d+ ?(min|m|h|d)( ago)?|\\d{1,2} [A-Z][a-z]{2})$")

/** An age such as "31 min ago" without "ago", or shorter still: "31m", "7h", "1d". */
private fun String.shortAge(compact: Boolean): String {
    if (!AgePattern.matches(this)) return this
    val bare = removeSuffix(" ago")
    if (!compact) return bare
    return when {
        bare == "Just now" -> "Now"
        bare == "Yesterday" -> "1d"
        bare.endsWith(" min") -> bare.removeSuffix(" min") + "m"
        bare.endsWith(" h") -> bare.removeSuffix(" h") + "h"
        bare.endsWith(" d") -> bare.removeSuffix(" d") + "d"
        else -> bare
    }
}

/** The details of a meta line from the fullest to the shortest, for [MediaMeta] to fit. */
private fun metaSteps(parts: List<String>, keepOne: Boolean): List<List<String>> {
    val steps = mutableListOf(parts)
    val bare = parts.map { it.shortAge(compact = false) }
    if (bare != parts) steps += bare
    var compact = parts.map { it.shortAge(compact = true) }
    if (compact != steps.last()) steps += compact
    // Drop counts and other non-age parts from the end, then everything but one part.
    while (compact.size > 1) {
        val index = compact.indexOfLast { !AgePattern.matches(it) && !it.matches(Regex("^(Now|\\d+[mhd])$")) }
        compact = if (index >= 0) compact.filterIndexed { i, _ -> i != index } else compact.dropLast(1)
        steps += compact
    }
    if (!keepOne && compact.isNotEmpty()) steps += emptyList<String>()
    return steps
}

/**
 * Remote image on the tile surface, cropped unless [contentScale] says otherwise. The image fades
 * in when it arrives; a missing or broken image leaves a quiet glyph on the tile instead of an
 * empty box. Instagram images are cached under a key that survives feed updates. Clip the
 * [modifier] to the wanted shape.
 */
@Composable
internal fun MediaImage(
    model: Any?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    fallbackIcon: ImageVector = BoxIcons.Feed,
    contentScale: ContentScale = ContentScale.Crop,
    background: Color = BoxTheme.colors.tile,
) {
    val colors = BoxTheme.colors
    val context = LocalContext.current
    var failed by remember(model) { mutableStateOf(model == null) }
    Box(modifier = modifier.background(background), contentAlignment = Alignment.Center) {
        if (failed) {
            Icon(fallbackIcon, contentDescription = null, tint = colors.textFaint, modifier = Modifier.size(22.dp))
        }
        if (model != null) {
            val request = remember(model) {
                ImageRequest.Builder(context).data(model).applyStableCacheKey(model).crossfade(true).build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                onSuccess = { failed = false },
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Small dark label over media, such as a duration or a content type, with an optional glyph. */
@Composable
internal fun MediaBadge(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .height(if (compact) 20.dp else 24.dp)
            .clip(RoundedCornerShape(if (compact) 6.dp else 8.dp))
            .background(colors.ground.copy(alpha = 0.72f))
            .padding(horizontal = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.text, modifier = Modifier.size(if (compact) 9.dp else 11.dp))
        }
        Text(
            text = text,
            style = (if (compact) BoxTheme.type.micro else BoxTheme.type.caption)
                .copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = colors.text,
            maxLines = 1,
        )
    }
}

/**
 * Pink play mark placed on media, in the button radius family; shows a pause glyph while
 * [playing]. It is a mark only: the element under it handles the tap.
 */
@Composable
internal fun PlayBadge(size: Dp, modifier: Modifier = Modifier, playing: Boolean = false) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(colors.pink)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = playing, animationSpec = BoxMotion.fade(), label = "playBadge") { shown ->
            Icon(
                imageVector = if (shown) BoxIcons.Pause else BoxIcons.Play,
                contentDescription = null,
                tint = colors.onPink,
                modifier = Modifier.size(size * 0.4f),
            )
        }
    }
}

/** Scrolls [listState] to the top whenever [filter] changes after the first composition. */
@Composable
private fun ScrollToTopOnChange(filter: String, listState: LazyListState) {
    var shown by remember { mutableStateOf(filter) }
    LaunchedEffect(filter) {
        if (filter != shown) {
            shown = filter
            listState.scrollToItem(0)
        }
    }
}

/** Space under a page's own filter chips, before its first card. */
private val ChipsBottom = 12.dp

/** A count with its noun, such as "1 story" or "48 stories". */
private fun counted(count: Int, one: String, many: String) = if (count == 1) "1 $one" else "$count $many"

// News

private val NewsFilters = listOf(
    FilterOption("ALL", "All"),
    FilterOption("HEADLINES", "Headlines"),
    FilterOption("PADDOCK", "Paddock"),
    FilterOption("EXTRAS", "Extras"),
)

private fun filterNews(articles: List<NewsArticle>, filter: String): List<NewsArticle> {
    val filtered = when (filter) {
        "HEADLINES" -> articles.filter {
            val category = NewsCategorizer.categorize(it.headline)
            category == NewsCategory.NUCLEAR || category == NewsCategory.MAJOR
        }
        "PADDOCK" -> articles.filter { NewsCategorizer.categorize(it.headline) == NewsCategory.PADDOCK }
        "EXTRAS" -> articles.filter {
            val category = NewsCategorizer.categorize(it.headline)
            category == NewsCategory.OTHERS || category == NewsCategory.HEADLINES
        }
        else -> articles
    }
    return filtered.distinctBy { it.feedKey() }
}

/**
 * News page: category chips, the newest story as the lead card with its summary, and the other
 * stories as photo cards under a "More stories" header. Pull down to refresh.
 */
@OptIn(ExperimentalMaterialApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun NewsPage(
    articles: List<NewsArticle>,
    selectedFilter: String,
    onFilterSelected: (String) -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenArticle: (String?) -> Unit,
    listState: LazyListState,
    bottomPadding: Dp,
) {
    val colors = BoxTheme.colors
    val filtered = remember(articles, selectedFilter) { filterNews(articles, selectedFilter) }
    var attempt by remember { mutableIntStateOf(0) }
    val phase = feedPhase(articles.isNotEmpty(), rememberLoadTimedOut(articles.isNotEmpty(), attempt))
    val refreshState = rememberPullRefreshState(refreshing = isRefreshing, onRefresh = onRefresh)
    ScrollToTopOnChange(selectedFilter, listState)
    val contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding + 16.dp)
    val chips: @Composable () -> Unit = {
        FilterChips(NewsFilters, selectedFilter, onFilterSelected, Modifier.padding(bottom = ChipsBottom))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pullRefresh(refreshState),
    ) {
        Crossfade(targetState = phase, animationSpec = BoxMotion.fade(), label = "newsPhase") { shown ->
            when (shown) {
                FeedPhase.Loading -> LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, userScrollEnabled = false) {
                    item(key = "filters") { chips() }
                    item(key = "skeleton") { StoryListSkeleton("More stories", NewsPhotoAspect) }
                }
                FeedPhase.Failed -> LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                    item(key = "filters") { chips() }
                    item(key = "retry") {
                        NoticeCard(
                            message = "News did not load. Check your connection, then try again or pull down to refresh.",
                            actionLabel = "Try again",
                            onAction = {
                                attempt++
                                onRefresh()
                            },
                        )
                    }
                }
                FeedPhase.Ready -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                    item(key = "filters", contentType = "filters") { chips() }
                    if (filtered.isEmpty()) {
                        item(key = "news-empty", contentType = "empty") {
                            NoticeCard(message = "There are no stories in this category right now.")
                        }
                    } else {
                        val lead = filtered.first()
                        item(key = "lead-${lead.feedKey()}", contentType = "news-lead") {
                            val tile = remember(lead, onOpenArticle) { lead.toNewsTile(onOpenArticle, withSummary = true) }
                            StoryCard(tile = tile, lead = true, modifier = Modifier.animateItemPlacement(BoxMotion.resize()))
                        }
                        val rest = filtered.drop(1)
                        if (rest.isNotEmpty()) {
                            item(key = "news-more", contentType = "header") {
                                CardSectionHeader(title = "More stories", action = counted(rest.size, "story", "stories"))
                            }
                            items(rest, key = { it.feedKey() }, contentType = { "news-card" }) { article ->
                                val tile = remember(article, onOpenArticle) { article.toNewsTile(onOpenArticle) }
                                StoryCard(
                                    tile = tile,
                                    lead = false,
                                    photoAspect = NewsPhotoAspect,
                                    modifier = Modifier.padding(bottom = CardStackGap),
                                )
                            }
                        }
                    }
                }
            }
        }
        PullRefreshIndicator(
            refreshing = isRefreshing,
            state = refreshState,
            modifier = Modifier.align(Alignment.TopCenter),
            backgroundColor = colors.tile,
            contentColor = colors.pink,
        )
    }
}

/** Skeleton of a story page: the lead card, the section header and the next card. */
@Composable
private fun StoryListSkeleton(header: String, photoAspect: Float) {
    Column {
        StoryCardSkeleton(lead = true)
        CardSectionHeader(title = header)
        StoryCardSkeleton(lead = false, photoAspect = photoAspect)
    }
}

// Videos

private val VideoFilters = listOf("Hot", "Latest", "Highlights", "Popular", "Official").map { FilterOption(it, it) }

private val HighlightPattern = Regex(
    "^(Race|FP1|FP2|FP3|Qualifying|Sprint|Sprint Qualifying)\\s+Highlights",
    RegexOption.IGNORE_CASE,
)

private val HighlightExclusions = listOf(
    Regex("#shorts", RegexOption.IGNORE_CASE),
    Regex("react", RegexOption.IGNORE_CASE),
    Regex("interview", RegexOption.IGNORE_CASE),
    Regex("debrief", RegexOption.IGNORE_CASE),
    Regex("press conference", RegexOption.IGNORE_CASE),
    Regex("\\bF2\\b", RegexOption.IGNORE_CASE),
    Regex("\\bF3\\b", RegexOption.IGNORE_CASE),
    Regex("Formula 2", RegexOption.IGNORE_CASE),
    Regex("Formula 3", RegexOption.IGNORE_CASE),
)

private fun F1Video.publishedInstant(): Instant = runCatching { Instant.parse(publishedDate) }.getOrDefault(Instant.EPOCH)

/** Applies a video filter with the same ordering rules as the previous Videos tab. */
private fun filterVideos(videos: List<F1Video>, filter: String): List<F1Video> {
    val result = when (filter) {
        "Hot" -> videos
        "Latest" -> videos.sortedByDescending { it.publishedInstant() }
        "Highlights" -> videos
            .filter { video -> HighlightPattern.containsMatchIn(video.title) && HighlightExclusions.none { it.containsMatchIn(video.title) } }
            .sortedByDescending { it.publishedInstant() }
        "Popular" -> {
            val now = Instant.now()
            // Each video is scored once, so the random factor cannot make the ordering inconsistent.
            val sorted = videos.map { video ->
                val randomFactor = 0.85 + (Math.random() * 0.30)
                val official = video.channelTitle == "FORMULA 1"
                val f1Weight = if (official) 0.6 else 1.0
                val hoursAge = runCatching {
                    java.time.Duration.between(Instant.parse(video.publishedDate), now).toHours().toDouble()
                }.getOrDefault(8760.0)
                val halfLifeHours = if (official) 4380.0 else 8760.0
                video to video.viewCount * randomFactor * f1Weight * Math.exp(-hoursAge / halfLifeHours)
            }.sortedByDescending { it.second }.map { it.first }
            val diversified = mutableListOf<F1Video>()
            val pending = sorted.toMutableList()
            while (pending.isNotEmpty()) {
                val candidate = pending.firstOrNull { video ->
                    diversified.takeLast(5).count { it.channelTitle == video.channelTitle } < 3
                } ?: pending.first()
                diversified.add(candidate)
                pending.remove(candidate)
            }
            diversified
        }
        "Official" -> videos.filter { it.channelTitle == "FORMULA 1" }.sortedByDescending { it.viewCount }
        else -> videos
    }
    return result.distinctBy { it.videoId }
}

/**
 * Videos page: filter chips, the first video as the lead card, and the rest as video cards under
 * a header that counts the videos of the filter.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideosPage(
    videos: List<F1Video>,
    selectedFilter: String,
    onFilterSelected: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    onRetry: () -> Unit,
    listState: LazyListState,
    bottomPadding: Dp,
) {
    val filtered = remember(videos, selectedFilter) { filterVideos(videos, selectedFilter) }
    var attempt by remember { mutableIntStateOf(0) }
    val phase = feedPhase(videos.isNotEmpty(), rememberLoadTimedOut(videos.isNotEmpty(), attempt))
    ScrollToTopOnChange(selectedFilter, listState)
    val contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding + 16.dp)
    val chips: @Composable () -> Unit = {
        FilterChips(VideoFilters, selectedFilter, onFilterSelected, Modifier.padding(bottom = ChipsBottom))
    }

    Crossfade(targetState = phase, animationSpec = BoxMotion.fade(), label = "videosPhase") { shown ->
        when (shown) {
            FeedPhase.Loading -> LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, userScrollEnabled = false) {
                item(key = "filters") { chips() }
                item(key = "skeleton") { StoryListSkeleton("More videos", StoryPhotoAspect) }
            }
            FeedPhase.Failed -> LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                item(key = "filters") { chips() }
                item(key = "retry") {
                    NoticeCard(
                        message = "Videos did not load. Check your connection, then try again.",
                        actionLabel = "Try again",
                        onAction = {
                            attempt++
                            onRetry()
                        },
                    )
                }
            }
            FeedPhase.Ready -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                item(key = "filters", contentType = "filters") { chips() }
                if (filtered.isEmpty()) {
                    item(key = "video-empty", contentType = "empty") {
                        NoticeCard(message = "There are no videos for this filter right now.")
                    }
                } else {
                    val lead = filtered.first()
                    item(key = "lead-${lead.videoId}", contentType = "video-lead") {
                        val tile = remember(lead, onOpenVideo) { lead.toNewsTile(onOpenVideo, withViews = true) }
                        StoryCard(tile = tile, lead = true, modifier = Modifier.animateItemPlacement(BoxMotion.resize()))
                    }
                    val rest = filtered.drop(1)
                    if (rest.isNotEmpty()) {
                        item(key = "video-more", contentType = "header") {
                            CardSectionHeader(title = "More videos", action = counted(rest.size, "video", "videos"))
                        }
                        items(rest, key = { "video-${it.videoId}" }, contentType = { "video-card" }) { video ->
                            val tile = remember(video, onOpenVideo) { video.toNewsTile(onOpenVideo, withViews = true) }
                            StoryCard(tile = tile, lead = false, modifier = Modifier.padding(bottom = CardStackGap))
                        }
                    }
                }
            }
        }
    }
}

// Podcasts

/** How many of a show's newest episodes its card lists. */
private const val EpisodesPerShow = 3

/** Height of the photo row of a show card: the artwork square and the show's name beside it. */
internal val ShowHeadHeight = 140.dp

/** Height of an episode line inside a show card, for skeletons. */
private val EpisodeLineHeight = 72.dp

/**
 * Podcasts page: every show as a card, the show with the newest episode first. The artwork forms
 * the card's top-left, the show's name and episode count sit beside it, and the newest episodes
 * are listed inside the same card with a play control each. The top of the card opens the show's
 * page with every episode.
 */
@Composable
internal fun PodcastsPage(
    podcasts: List<Podcast>,
    currentEpisode: PodcastEpisode?,
    isPlaying: Boolean,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onPlayPause: () -> Unit,
    onOpenPodcast: (Podcast) -> Unit,
    onRetry: () -> Unit,
    bottomPadding: Dp,
) {
    var attempt by remember { mutableIntStateOf(0) }
    val phase = feedPhase(podcasts.isNotEmpty(), rememberLoadTimedOut(podcasts.isNotEmpty(), attempt))
    val shows = remember(podcasts) {
        podcasts.distinctBy { it.name }
            .sortedByDescending { show -> show.episodes.maxOfOrNull { parseFeedDate(it.publishedDate) } }
    }
    val toggle: (PodcastEpisode) -> Unit = { episode ->
        if (currentEpisode?.audioUrl == episode.audioUrl) onPlayPause() else onPlayEpisode(episode)
    }
    val contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding + 16.dp)

    Crossfade(targetState = phase, animationSpec = BoxMotion.fade(), label = "podcastsPhase") { shown ->
        when (shown) {
            FeedPhase.Loading -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = PageTop),
                verticalArrangement = Arrangement.spacedBy(CardStackGap),
            ) {
                repeat(2) { ShowCardSkeleton() }
            }
            FeedPhase.Failed -> Column(Modifier.fillMaxSize().padding(top = PageTop)) {
                NoticeCard(
                    message = "Podcasts did not load. Check your connection, then try again.",
                    actionLabel = "Try again",
                    onAction = {
                        attempt++
                        onRetry()
                    },
                )
            }
            FeedPhase.Ready -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(CardStackGap),
            ) {
                items(shows, key = { "show-${it.name}" }, contentType = { "show" }) { podcast ->
                    val episodes = remember(podcast) {
                        podcast.episodes.distinctBy { it.audioUrl }
                            .sortedByDescending { parseFeedDate(it.publishedDate) }
                            .take(EpisodesPerShow)
                    }
                    Column(
                        Modifier
                            .padding(horizontal = Gutter)
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(BoxTheme.colors.card),
                    ) {
                        ShowHead(podcast = podcast, onOpen = { onOpenPodcast(podcast) })
                        Spacer(Modifier.height(6.dp))
                        episodes.forEach { episode ->
                            val current = currentEpisode?.audioUrl == episode.audioUrl
                            EpisodeLine(
                                episode = episode,
                                current = current,
                                playing = current && isPlaying,
                                onClick = { toggle(episode) },
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

/**
 * The top of a show card: the artwork as the card's photo on the left, a square of the row's
 * height, and the show's name in the display face beside it over the episode count. With [onOpen]
 * the row opens the show and the count reads as a link.
 */
@Composable
internal fun ShowHead(podcast: Podcast, onOpen: (() -> Unit)?, height: Dp = ShowHeadHeight) {
    val colors = BoxTheme.colors
    val count = counted(podcast.episodes.size, "episode", "episodes")
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .then(if (onOpen != null) Modifier.tap("Open ${podcast.name}", onOpen) else Modifier)
            .semantics(mergeDescendants = true) {},
    ) {
        MediaImage(
            model = podcast.imageUrl.ifBlank { null },
            modifier = Modifier
                .size(height)
                .clip(RectangleShape),
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
        ) {
            FittedDisplayName(
                text = podcast.name.uppercase(),
                style = cardDisplayTitle().copy(fontSize = 22.sp, lineHeight = 25.sp),
                maxLines = 3,
                minSize = 15.sp,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = count,
                    style = if (onOpen != null) BoxTheme.type.action else BoxTheme.type.label,
                    color = colors.text2,
                    maxLines = 1,
                )
                if (onOpen != null) {
                    Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/**
 * One episode inside a show card: the play control (pink for the current episode), the title cut
 * at a whole word and the age with the duration. A tap plays it, or pauses and resumes it when it
 * is the current episode.
 */
@Composable
internal fun EpisodeLine(episode: PodcastEpisode, current: Boolean, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = EpisodeLineHeight)
            .tap(if (playing) "Pause episode" else "Play episode", onClick)
            .semantics(mergeDescendants = true) {}
            .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayButton(playing = playing, current = current, onClick = onClick, size = 44.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            WholeWordText(
                text = episode.title,
                style = BoxTheme.type.labelStrong.copy(fontSize = 14.sp, lineHeight = 18.sp),
                maxLines = 2,
            )
            MediaMeta(source = null, details = listOf(relativeAge(episode.publishedDate), episode.duration))
        }
    }
}

/** Skeleton of a show card at its loaded height. */
@Composable
private fun ShowCardSkeleton() {
    Column(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        Row(Modifier.height(ShowHeadHeight)) {
            SkeletonBlock(Modifier.size(ShowHeadHeight), shape = RectangleShape)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextBarSkeleton(0.8f, height = 18.dp)
                TextBarSkeleton(0.55f, height = 18.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        repeat(EpisodesPerShow) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(EpisodeLineHeight)
                    .padding(start = 10.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(Modifier.size(44.dp), shape = RoundedCornerShape(13.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextBarSkeleton(0.9f)
                    TextBarSkeleton(0.4f, height = 10.dp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
