package com.f1tracker.ui.redesign.today.paddock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import com.f1tracker.data.instagram.coverUrl
import com.f1tracker.ui.design.paddock.NewsBento
import com.f1tracker.ui.design.paddock.NewsColumn
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.paddock.NewsTile
import com.f1tracker.ui.redesign.feed.articleUrl
import com.f1tracker.ui.redesign.feed.captionTitle
import com.f1tracker.ui.redesign.feed.channelLabel
import com.f1tracker.ui.redesign.feed.handle
import com.f1tracker.ui.redesign.feed.imageUrl
import com.f1tracker.ui.redesign.feed.relativeAge
import com.f1tracker.ui.redesign.feed.sourceLabel
import com.f1tracker.ui.redesign.today.BentoBlock
import com.f1tracker.ui.redesign.today.LatestItem

/**
 * Home's Latest: the newest stories, videos and reels as a [NewsBento]. Each tile opens its story,
 * video or reel as the Feed tab does.
 */
@Composable
internal fun LatestNews(
    blocks: List<BentoBlock>,
    onOpenArticle: (String?) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenReel: (String) -> Unit,
) {
    val columns = remember(blocks) {
        blocks.map { block ->
            when (block) {
                is BentoBlock.Tall -> NewsColumn.Large(block.item.toTile(true, onOpenArticle, onOpenVideo, onOpenReel))
                is BentoBlock.Stack -> NewsColumn.Pair(
                    top = block.top.toTile(block.bottom == null, onOpenArticle, onOpenVideo, onOpenReel),
                    bottom = block.bottom?.toTile(false, onOpenArticle, onOpenVideo, onOpenReel),
                )
            }
        }
    }
    NewsBento(columns)
}

private fun LatestItem.toTile(
    large: Boolean,
    onOpenArticle: (String?) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenReel: (String) -> Unit,
): NewsTile = when (this) {
    is LatestItem.Article -> NewsTile(
        key = key,
        image = article.imageUrl(),
        title = article.headline,
        source = article.sourceLabel(),
        details = listOf(relativeAge(article.published)),
        badge = null,
        imageAlignment = BiasAlignment(0.2f, -0.2f),
        clickLabel = "Read article",
        onClick = { onOpenArticle(article.articleUrl()) },
    )
    is LatestItem.Video -> NewsTile(
        key = key,
        image = video.thumbnailUrl,
        title = video.title,
        source = channelLabel(video.channelTitle),
        details = listOf(relativeAge(video.publishedDate)),
        badge = video.duration.takeIf { it.isNotBlank() } ?: "Video",
        badgeIcon = BoxIcons.Play,
        imageAlignment = Alignment.Center,
        clickLabel = "Play video",
        onClick = { onOpenVideo(video.videoId) },
    )
    is LatestItem.Reel -> NewsTile(
        key = key,
        image = post.coverUrl(),
        title = post.captionTitle(),
        source = post.handle(),
        details = listOf(relativeAge(post.timestamp.orEmpty())),
        badge = "Reel",
        badgeIcon = BoxIcons.Play,
        // Reel covers are portrait; the upper part usually holds the subject.
        imageAlignment = BiasAlignment(0f, if (large) -0.3f else -0.5f),
        clickLabel = "Play reel",
        onClick = { onOpenReel(post.permalink) },
    )
}
