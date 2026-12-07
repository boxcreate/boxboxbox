package com.f1tracker.ui.redesign.feed

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.f1tracker.data.models.F1Video
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.data.models.NewsArticle
import com.f1tracker.data.models.Podcast
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CarouselGap
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NewsTile
import com.f1tracker.ui.design.paddock.NewsTileCard
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.SmallTileHeight
import com.f1tracker.ui.design.paddock.WideTileCard
import com.f1tracker.ui.design.paddock.cardSection

private const val MinQueryLength = 2
private const val MaxResultsPerSection = 20

/** One search hit, shown as a small tile of the bento. */
private sealed interface SearchHit {
    val key: String

    class Article(val article: NewsArticle) : SearchHit {
        override val key = "search-${article.feedKey()}"
    }

    class Video(val video: F1Video) : SearchHit {
        override val key = "search-video-${video.videoId}"
    }

    class Post(val post: InstagramPost) : SearchHit {
        override val key = "search-post-${post.id}"
    }

    class Episode(val episode: PodcastEpisode, val podcast: Podcast) : SearchHit {
        override val key = "search-episode-${episode.audioUrl}"
    }
}

private class SearchSection(val title: String, val hits: List<SearchHit>)

private fun searchFeed(
    query: String,
    news: List<NewsArticle>,
    videos: List<F1Video>,
    posts: List<InstagramPost>,
    podcasts: List<Podcast>,
): List<SearchSection> {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    fun matches(vararg fields: String?): Boolean {
        val text = fields.filterNotNull().joinToString(" ").lowercase()
        return terms.all { text.contains(it) }
    }
    val sections = listOf(
        SearchSection(
            "News",
            news.distinctBy { it.feedKey() }.filter { matches(it.headline, it.description, it.source) }
                .take(MaxResultsPerSection).map { SearchHit.Article(it) },
        ),
        SearchSection(
            "Videos",
            videos.distinctBy { it.videoId }.filter { matches(it.title, it.channelTitle) }
                .take(MaxResultsPerSection).map { SearchHit.Video(it) },
        ),
        SearchSection(
            "Social",
            posts.distinctBy { it.id }.filter { matches(it.caption, it.author) }
                .take(MaxResultsPerSection).map { SearchHit.Post(it) },
        ),
        SearchSection(
            "Podcasts",
            podcasts.flatMap { podcast -> podcast.episodes.map { podcast to it } }
                .distinctBy { it.second.audioUrl }
                .filter { (podcast, episode) -> matches(episode.title, podcast.name) }
                .take(MaxResultsPerSection)
                .map { (podcast, episode) -> SearchHit.Episode(episode, podcast) },
        ),
    )
    return sections.filter { it.hits.isNotEmpty() }
}

/**
 * Full-screen search over the loaded feed content: news headlines, video titles, post captions
 * and podcast episode titles. Back or the close button dismisses it.
 */
@Composable
internal fun FeedSearchOverlay(
    news: List<NewsArticle>,
    videos: List<F1Video>,
    posts: List<InstagramPost>,
    podcasts: List<Podcast>,
    contentPadding: PaddingValues,
    onDismiss: () -> Unit,
    onOpenArticle: (String?) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenPost: (InstagramPost) -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val trimmed = query.trim()
    val sections = remember(trimmed, news, videos, posts, podcasts) {
        if (trimmed.length < MinQueryLength) emptyList() else searchFeed(trimmed, news, videos, posts, podcasts)
    }

    BackHandler(onBack = onDismiss)
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val open: (SearchHit) -> Unit = { hit ->
        when (hit) {
            is SearchHit.Article -> onOpenArticle(hit.article.articleUrl())
            is SearchHit.Video -> onOpenVideo(hit.video.videoId)
            is SearchHit.Post -> onOpenPost(hit.post)
            is SearchHit.Episode -> onPlayEpisode(hit.episode)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.ground)
            .padding(top = contentPadding.calculateTopPadding() + 10.dp)
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Gutter, end = Gutter - 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(ButtonShape)
                    .background(colors.tile)
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(BoxIcons.Search, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(text = "Search the feed", style = type.body, color = colors.text3, maxLines = 1)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = type.body.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.pink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .semantics { contentDescription = "Search the feed" },
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(ButtonShape)
                            .clickable(role = Role.Button, onClickLabel = "Clear search") { query = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = colors.text2, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(ButtonShape)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "Cancel", style = type.action, color = colors.text)
            }
        }
        when {
            trimmed.length < MinQueryLength -> NoticeCard(
                message = "Find news headlines, videos, posts and podcast episodes that have loaded in the feed.",
                modifier = Modifier.padding(top = 16.dp),
            )
            sections.isEmpty() -> NoticeCard(
                message = "Nothing in the feed matches “$trimmed”.",
                modifier = Modifier.padding(top = 16.dp),
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
            ) {
                sections.forEachIndexed { index, section ->
                    cardSection(
                        key = "section-${section.title}",
                        title = section.title,
                        action = if (section.hits.size == 1) "1 result" else "${section.hits.size} results",
                        first = index == 0,
                    )
                    val rows = section.hits.chunked(2)
                    items(rows, key = { row -> "row-${row.first().key}" }, contentType = { "hits" }) { row ->
                        BoxWithConstraints(
                            Modifier
                                .padding(start = Gutter, end = Gutter, bottom = CarouselGap)
                                .fillMaxWidth()
                                .height(SmallTileHeight),
                        ) {
                            // A lone hit spans the row, its photo as wide as a column of the grid.
                            val photoFraction = ((maxWidth - CarouselGap) / 2) / maxWidth
                            Row(horizontalArrangement = Arrangement.spacedBy(CarouselGap)) {
                                row.forEach { hit ->
                                    val tile = remember(hit) { hit.toTile { open(hit) } }
                                    if (row.size == 1) {
                                        WideTileCard(
                                            tile = tile,
                                            photoFraction = photoFraction,
                                            maxLines = 5,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        NewsTileCard(tile = tile, large = false, modifier = Modifier.weight(1f).fillMaxHeight())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [this] hit as a small tile that runs [onClick]. */
private fun SearchHit.toTile(onClick: () -> Unit): NewsTile = when (this) {
    is SearchHit.Article -> article.toNewsTile({ onClick() })
    is SearchHit.Video -> video.toNewsTile({ onClick() }, withViews = false)
    is SearchHit.Post -> if (post.isVideo()) {
        post.toReelTile(onClick)
    } else {
        NewsTile(
            key = key,
            image = post.previewImageUrl(),
            title = post.tileTitle(),
            source = post.handle(),
            details = listOf(relativeAge(post.timestamp)),
            clickLabel = "Open post",
            onClick = onClick,
            badge = "Post",
        )
    }
    is SearchHit.Episode -> NewsTile(
        key = key,
        image = episode.imageUrl.ifBlank { podcast.imageUrl },
        title = episode.title,
        source = podcast.name,
        details = listOf(episode.duration),
        clickLabel = "Play episode",
        onClick = onClick,
        badge = "Podcast",
        badgeIcon = Icons.Filled.Headphones,
    )
}
