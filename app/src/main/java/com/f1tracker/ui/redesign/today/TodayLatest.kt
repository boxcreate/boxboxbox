package com.f1tracker.ui.redesign.today

import com.f1tracker.data.instagram.playsInApp
import androidx.compose.foundation.layout.Column
import com.f1tracker.data.instagram.InstagramCuration
import com.f1tracker.data.instagram.coverUrl
import com.f1tracker.data.instagram.playableVideoUrl
import com.f1tracker.data.models.F1Video
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.data.models.NewsArticle
import com.f1tracker.ui.redesign.feed.articleUrl
import com.f1tracker.ui.redesign.feed.captionTitle
import com.f1tracker.ui.redesign.feed.feedKey
import com.f1tracker.ui.redesign.feed.imageUrl
import com.f1tracker.ui.redesign.feed.parseFeedDate
import java.time.ZonedDateTime

/** Item of the Latest bento on the Today tab. */
internal sealed interface LatestItem {
    /** Stable identifier, unique within the row. */
    val key: String

    /** Publication time, used to interleave the kinds. */
    val published: ZonedDateTime

    data class Article(val article: NewsArticle) : LatestItem {
        override val key: String get() = article.feedKey()
        override val published: ZonedDateTime = parseFeedDate(article.published)
    }

    data class Video(val video: F1Video) : LatestItem {
        override val key: String get() = "video-${video.videoId}"
        override val published: ZonedDateTime = parseFeedDate(video.publishedDate)
    }

    /** Instagram reel that plays in the app. */
    data class Reel(val post: InstagramPost) : LatestItem {
        override val key: String get() = "reel-${post.id}"
        override val published: ZonedDateTime = parseFeedDate(post.timestamp.orEmpty())
    }
}

/** Column of the Latest bento: one tall tile, or two tiles stacked. */
internal sealed interface BentoBlock {
    val key: String

    data class Tall(val item: LatestItem) : BentoBlock {
        override val key: String get() = "tall-${item.key}"
    }

    data class Stack(val top: LatestItem, val bottom: LatestItem?) : BentoBlock {
        override val key: String get() = "stack-${top.key}"
    }
}

/**
 * The newest news stories, videos and reels as a bento: a tall lead tile, two stacked tiles, a
 * second tall tile and two more stacked tiles.
 *
 * The lead is the newer of the top story and the newest reel that plays in the app; the second
 * tall tile is the other one, since tall tiles suit portrait reel covers and headline stories.
 * The stacks mix videos and the next stories. Only stories with a header image and a link, videos
 * with a thumbnail and playable reels with a caption are used, so every tile has an image and a
 * title. [posts] are the Feed's curated posts; [InstagramCuration.curateReels] orders the
 * playable reels newest first.
 */
internal fun buildLatestBento(
    news: List<NewsArticle>,
    videos: List<F1Video>,
    posts: List<InstagramPost>,
): List<BentoBlock> {
    val articles = ArrayDeque(
        news.filter { it.imageUrl() != null && it.articleUrl() != null && it.headline.isNotBlank() }
            .distinctBy { it.feedKey() }
            .map { LatestItem.Article(it) }
            .sortedByDescending { it.published },
    )
    val clips = ArrayDeque(
        videos.filter { it.thumbnailUrl.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.videoId }
            .map { LatestItem.Video(it) }
            .sortedByDescending { it.published },
    )
    val reels = ArrayDeque(
        InstagramCuration.curateReels(posts)
            .filter { it.playsInApp() && it.coverUrl() != null && it.captionTitle().isNotEmpty() }
            .distinctBy { it.id }
            .map { LatestItem.Reel(it) },
    )
    val topStory = articles.firstOrNull()
    val topReel = reels.firstOrNull()
    val reelLeads = topReel != null && (topStory == null || !topReel.published.isBefore(topStory.published))
    val lead: LatestItem = (if (reelLeads) reels.removeFirstOrNull() else articles.removeFirstOrNull())
        ?: clips.removeFirstOrNull()
        ?: return emptyList()
    val firstStack = stackOf(
        clips.removeFirstOrNull() ?: articles.removeFirstOrNull(),
        articles.removeFirstOrNull() ?: clips.removeFirstOrNull() ?: reels.removeFirstOrNull(),
    )
    val secondTall: LatestItem? = if (reelLeads) {
        articles.removeFirstOrNull() ?: reels.removeFirstOrNull()
    } else {
        reels.removeFirstOrNull() ?: articles.removeFirstOrNull()
    }
    val secondStack = stackOf(
        articles.removeFirstOrNull() ?: clips.removeFirstOrNull(),
        clips.removeFirstOrNull() ?: articles.removeFirstOrNull() ?: reels.removeFirstOrNull(),
    )
    return listOfNotNull(BentoBlock.Tall(lead), firstStack, secondTall?.let { BentoBlock.Tall(it) }, secondStack)
}

private fun stackOf(top: LatestItem?, bottom: LatestItem?): BentoBlock.Stack? = when {
    top != null -> BentoBlock.Stack(top, bottom)
    bottom != null -> BentoBlock.Stack(bottom, null)
    else -> null
}
