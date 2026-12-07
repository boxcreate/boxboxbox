package com.f1tracker.ui.redesign.feed

import com.f1tracker.data.instagram.playsInApp
import com.f1tracker.data.instagram.InstagramCuration
import com.f1tracker.data.instagram.coverUrl
import com.f1tracker.data.instagram.isVideoPost
import com.f1tracker.data.instagram.playableVideoUrl
import com.f1tracker.data.models.F1Video
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.data.models.NewsArticle
import com.f1tracker.data.models.Podcast
import com.f1tracker.data.models.PodcastEpisode
import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Item shown as a tile in the Latest grid. */
internal sealed interface LatestTile {
    /** Stable identifier, unique within the grid. */
    val key: String

    data class Video(val video: F1Video) : LatestTile {
        override val key: String get() = "video-${video.videoId}"
    }

    /** Instagram image or carousel post. */
    data class Post(val post: InstagramPost) : LatestTile {
        override val key: String get() = "post-${post.id}"
    }

    /** Instagram video post that plays in the app, opened in the reels player. */
    data class Reel(val post: InstagramPost) : LatestTile {
        override val key: String get() = "reel-${post.id}"
    }

    data class Article(val article: NewsArticle) : LatestTile {
        override val key: String get() = article.feedKey()
    }

    data class Episode(val episode: PodcastEpisode, val podcast: Podcast) : LatestTile {
        override val key: String get() = "episode-${episode.audioUrl}"
    }

    /** A game; one is featured in the first block, where it shows without scrolling. */
    data class GameTile(val game: com.f1tracker.ui.games.Game) : LatestTile {
        override val key: String get() = "game-${game.key}"
    }
}

/** Row of the Latest list. */
internal sealed interface LatestRow {
    val key: String

    /** A full-width story card: the newest video of a block, or a tile left on its own. */
    data class Hero(val tile: LatestTile) : LatestRow {
        override val key: String get() = "hero-${tile.key}"
    }

    /**
     * A strip of tiles swiped sideways, the same news bento as Home's: large tiles and columns of two
     * small tiles, at Home's sizes.
     */
    data class Strip(val columns: List<LatestColumn>) : LatestRow {
        override val key: String get() = "strip-${columns.first().key}"
    }
}

/** A column of a [LatestRow.Strip]: one large tile, or two small tiles stacked. */
internal sealed interface LatestColumn {
    val key: String

    data class Large(val tile: LatestTile) : LatestColumn {
        override val key: String get() = "large-${tile.key}"
    }

    /** Two tiles stacked; with no [bottom], [top] takes the column's full height as a large tile. */
    data class Pair(val top: LatestTile, val bottom: LatestTile?) : LatestColumn {
        override val key: String get() = "pair-${top.key}"
    }
}

/** Upper bound on the number of repeating blocks (video, two bento rows) in the Latest grid. */
private const val MaxLatestBlocks = 6

/**
 * Interleaves the newest videos, Instagram posts and reels, news and podcast episodes into rows.
 * Each block is a video hero, then a strip of tiles swiped sideways (the news bento of Home, at
 * Home's sizes): a post or reel as a large tile beside a story and a reel, then a podcast episode as
 * a large tile beside two stories. In the first block the story beside the post is replaced by the
 * day's featured game, so a game shows without scrolling.
 * A block left with a single tile shows it as a hero, so no strip is a lone tile.
 *
 * [posts] arrive curated and newest first. Reel tiles take only reels that play in the app, since
 * a tile that opens a player which cannot play is a dead end.
 */
internal fun buildLatestRows(
    videos: List<F1Video>,
    posts: List<InstagramPost>,
    news: List<NewsArticle>,
    podcasts: List<Podcast>,
): List<LatestRow> {
    val videoQueue = ArrayDeque(
        videos.distinctBy { it.videoId }
            .sortedByDescending { parseFeedDate(it.publishedDate) }
            .take(MaxLatestBlocks),
    )
    val uniquePosts = posts.distinctBy { it.id }
    val postQueue = ArrayDeque(uniquePosts.filter { !it.isVideo() && it.previewImageUrl() != null }.take(MaxLatestBlocks))
    val reelQueue = ArrayDeque(
        uniquePosts.filter { it.isVideo() && it.playsInApp() && it.previewImageUrl() != null }.take(MaxLatestBlocks * 2),
    )
    val newsQueue = ArrayDeque(
        news.distinctBy { it.feedKey() }
            .sortedByDescending { parseFeedDate(it.published) }
            .take(MaxLatestBlocks * 4),
    )
    val episodeQueue = ArrayDeque(
        podcasts.distinctBy { it.name }.take(3).mapNotNull { podcast ->
            podcast.episodes.maxByOrNull { parseFeedDate(it.publishedDate) }?.let { LatestTile.Episode(it, podcast) }
        }.distinctBy { it.key },
    )
    fun nextStory(): LatestTile? = newsQueue.removeFirstOrNull()?.let { LatestTile.Article(it) }

    val rows = mutableListOf<LatestRow>()

    /** A group of up to three tiles as a large column and, beside it, a column of the rest. */
    fun columnsOf(tiles: List<LatestTile>): List<LatestColumn> = when (tiles.size) {
        0 -> emptyList()
        1 -> listOf(LatestColumn.Large(tiles[0]))
        else -> listOf(LatestColumn.Large(tiles[0]), LatestColumn.Pair(tiles[1], tiles.getOrNull(2)))
    }

    fun addStrip(first: List<LatestTile>, second: List<LatestTile>) {
        val tiles = first + second
        when (tiles.size) {
            0 -> Unit
            1 -> rows += LatestRow.Hero(tiles[0])
            else -> rows += LatestRow.Strip(columnsOf(first) + columnsOf(second))
        }
    }

    // The first block always gives its top-right tile, which shows without scrolling, to a game; a
    // different game is featured each day.
    val featuredGame = com.f1tracker.ui.games.Game.entries.let { games ->
        games[java.time.LocalDate.now().dayOfYear % games.size]
    }
    var gamePlaced = false
    for (block in 0 until MaxLatestBlocks) {
        videoQueue.removeFirstOrNull()?.let { rows += LatestRow.Hero(LatestTile.Video(it)) }

        val social: LatestTile? = postQueue.removeFirstOrNull()?.let { LatestTile.Post(it) }
            ?: reelQueue.removeFirstOrNull()?.let { LatestTile.Reel(it) }
        val first = listOfNotNull(
            social ?: nextStory(),
            if (!gamePlaced) LatestTile.GameTile(featuredGame).also { gamePlaced = true } else nextStory(),
            reelQueue.removeFirstOrNull()?.let { LatestTile.Reel(it) } ?: nextStory(),
        )

        val second = listOfNotNull(
            episodeQueue.removeFirstOrNull() ?: nextStory(),
            nextStory(),
            nextStory(),
        )
        addStrip(first, second)

        if (videoQueue.isEmpty() && postQueue.isEmpty() && reelQueue.isEmpty() && newsQueue.isEmpty() && episodeQueue.isEmpty()) {
            break
        }
    }
    return rows
}

internal fun InstagramPost.isVideo(): Boolean = isVideoPost()

/** Still image for a post: the cover for videos, otherwise the image or first carousel item. */
internal fun InstagramPost.previewImageUrl(): String? = coverUrl()

/**
 * First line of a post caption that has words in it, used as its title; a caption made only of
 * dots or emoji gives its first line.
 */
internal fun InstagramPost.captionTitle(): String {
    val lines = caption.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    return lines.firstOrNull { line -> line.any { it.isLetterOrDigit() } } ?: lines.firstOrNull().orEmpty()
}

/** Title of a post's tile: its caption title, or "Reel from @handle" when the caption has no words. */
internal fun InstagramPost.tileTitle(): String =
    captionTitle().takeIf { title -> title.any { it.isLetterOrDigit() } }
        ?: (if (isVideo()) "Reel from " else "Post from ") + handle()

internal fun InstagramPost.authorName(): String = author?.takeIf { it.isNotBlank() } ?: "instagram"

/** Header image of a news story, preferring the "header" rendition. */
internal fun NewsArticle.imageUrl(): String? =
    (images?.firstOrNull { it.type == "header" } ?: images?.firstOrNull())?.url

internal fun NewsArticle.feedKey(): String = "news-$id-${headline.hashCode()}"

internal fun NewsArticle.articleUrl(): String? = links?.web?.href?.takeIf { it.isNotBlank() }

/** Publisher shown on a story: the reported source, or a name derived from the link's host. */
internal fun NewsArticle.sourceLabel(): String? {
    source?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val link = articleUrl()?.lowercase() ?: return null
    return when {
        "formula1.com" in link -> "Formula 1"
        "motorsport.com" in link -> "Motorsport.com"
        "espn" in link -> "ESPN"
        else -> null
    }
}

/** Instagram handle of the post's author, such as "@f1". */
internal fun InstagramPost.handle(): String = "@" + authorName().removePrefix("@")

/** Parses ISO-8601, Instagram and RFC-1123 dates; unknown formats sort as one year old. */
internal fun parseFeedDate(value: String): ZonedDateTime = parseFeedDateOrNull(value) ?: ZonedDateTime.now().minusYears(1)

/**
 * Parses ISO-8601 dates, Instagram timestamps whose offset has no colon (`+0000`) and RFC-1123
 * dates; null for anything else.
 */
private fun parseFeedDateOrNull(value: String): ZonedDateTime? =
    runCatching { ZonedDateTime.parse(value, DateTimeFormatter.ISO_DATE_TIME) }.getOrNull()
        ?: InstagramCuration.parseTimestamp(value)?.atZone(ZoneOffset.UTC)
        ?: runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME) }.getOrNull()

/** Age such as "12 min ago", "3 h ago", "Yesterday" or "6 Dec"; empty when the date is unknown. */
internal fun relativeAge(value: String, now: ZonedDateTime = ZonedDateTime.now()): String {
    val date = parseFeedDateOrNull(value) ?: return ""
    val minutes = Duration.between(date, now).toMinutes()
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} h ago"
        minutes < 48 * 60 -> "Yesterday"
        minutes < 7 * 24 * 60 -> "${minutes / (24 * 60)} d ago"
        else -> date.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
    }
}
