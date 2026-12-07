package com.f1tracker.data.instagram

import com.f1tracker.data.models.InstagramChildrenWrapper
import com.f1tracker.data.models.InstagramMedia
import com.f1tracker.data.models.InstagramPost
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * Rules that turn the Instagram feed files into the lists the app shows.
 *
 * The files are written by a scheduled workflow from the Instagram Graph API. Three properties of
 * that data shape these rules:
 * - Timestamps carry a numeric offset without a colon, such as `2026-12-06T10:51:33+0000`, which
 *   `Instant.parse` and the ISO formatters of `java.time` reject.
 * - Media URLs are signed CDN links. The `oe` query parameter holds the expiry as a hexadecimal
 *   Unix time, after which the CDN answers 403.
 * - The API omits `media_url` for videos that use licensed music, so many reels, including most
 *   from the official account, carry only a cover image and cannot be played in the app.
 */
object InstagramCuration {

    /** Margin before a signed URL's expiry from which it is treated as expired. */
    private val ExpiryMargin: Duration = Duration.ofMinutes(15)

    /** Longest run of consecutive posts from one account before another account is moved up. */
    private const val MaxAuthorRun = 2

    /** How far ahead the author spreading may look for a post from another account. */
    private const val AuthorLookAhead = 6

    private val CompactOffsetFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ")
    private val ExpiryParameter = Regex("[?&]oe=([0-9A-Fa-f]{1,16})(?:&|$)")
    private val StpParameter = Regex("[?&]stp=([^&]+)")
    internal val ShortcodePattern = Regex("instagram\\.com/(?:[^/]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)")

    /** Parses an Instagram timestamp, with or without a colon in the offset; null when unreadable. */
    fun parseTimestamp(value: String?): Instant? {
        if (value.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(value, CompactOffsetFormatter).toInstant() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
            ?: runCatching { Instant.parse(value) }.getOrNull()
    }

    /** Expiry of a signed CDN URL from its `oe` parameter, or null when the URL carries none. */
    fun urlExpiry(url: String?): Instant? {
        if (url.isNullOrBlank()) return null
        val hex = ExpiryParameter.find(url)?.groupValues?.getOrNull(1) ?: return null
        return hex.toLongOrNull(16)?.let { Instant.ofEpochSecond(it) }
    }

    /** True when [url] is present and its signature, if any, is still valid at [now]. */
    fun isUsable(url: String?, now: Instant): Boolean {
        if (url.isNullOrBlank()) return false
        val expiry = urlExpiry(url) ?: return true
        return expiry.isAfter(now.plus(ExpiryMargin))
    }

    /** True for URLs served by Instagram's or Facebook's CDN. */
    fun isInstagramCdn(url: String): Boolean {
        val host = url.substringAfter("://", "").substringBefore('/').substringBefore('?').lowercase()
        return host.endsWith("cdninstagram.com") || host.endsWith("fbcdn.net")
    }

    /**
     * Cache key that stays the same when the CDN signs the same file again. The path identifies the
     * file and the `stp` parameter its rendition; the host and signature parameters change between
     * feed updates and are left out.
     */
    fun cacheKey(url: String): String {
        val withoutScheme = url.substringAfter("://", url)
        val path = withoutScheme.substringAfter('/', "").substringBefore('?')
        if (path.isEmpty()) return url
        val rendition = StpParameter.find(url)?.groupValues?.getOrNull(1)
        return if (rendition != null) "ig/$path?stp=$rendition" else "ig/$path"
    }

    /**
     * Posts for the Social page and the Latest grid: one entry per post, only posts with a usable
     * cover image, newest first, with no more than two posts in a row from one account.
     */
    fun curateFeed(posts: List<InstagramPost>, now: Instant = Instant.now()): List<InstagramPost> {
        val usable = dedupe(posts.mapNotNull { it.withUsableMedia(now) })
            .filter { it.coverUrl() != null }
        return spreadAuthors(newestFirst(usable))
    }

    /**
     * Posts for the reels player. Reels that play in the app, from their video file or through
     * Instagram's embedded player, come first, newest first; video posts that can only be opened in
     * Instagram follow, also newest first, so a reel opened from the feed can still be found. Image
     * posts are left out.
     */
    fun curateReels(posts: List<InstagramPost>, now: Instant = Instant.now()): List<InstagramPost> {
        val candidates = dedupe(posts.mapNotNull { it.withUsableMedia(now) })
            .filter { it.isVideoPost() || it.playableVideoUrl() != null }
        val (playable, coverOnly) = candidates.partition { it.playsInApp() }
        return spreadAuthors(newestFirst(playable)) +
            spreadAuthors(newestFirst(coverOnly.filter { it.coverUrl() != null }))
    }

    /** Sorts by publication time, newest first; posts without a readable time go last. */
    private fun newestFirst(posts: List<InstagramPost>): List<InstagramPost> =
        posts.map { it to (it.publishedAt() ?: Instant.EPOCH) }
            .sortedWith(compareByDescending<Pair<InstagramPost, Instant>> { it.second }.thenBy { it.first.id })
            .map { it.first }

    /**
     * One entry per post, matched by shortcode and by id. Among duplicates the entry that can be
     * played wins, then the one listed first.
     */
    private fun dedupe(posts: List<InstagramPost>): List<InstagramPost> {
        val chosen = LinkedHashMap<String, InstagramPost>()
        val idToKey = HashMap<String, String>()
        for (post in posts) {
            val key = idToKey[post.id] ?: post.shortcode() ?: post.id
            val existing = chosen[key]
            if (existing == null || (existing.playableVideoUrl() == null && post.playableVideoUrl() != null)) {
                chosen[key] = post
            }
            idToKey[post.id] = key
        }
        return chosen.values.toList()
    }

    /**
     * Keeps the order but moves a post from another account up, from at most [AuthorLookAhead]
     * places further down, whenever [MaxAuthorRun] posts in a row come from the same account.
     */
    private fun spreadAuthors(posts: List<InstagramPost>): List<InstagramPost> {
        val pending = posts.toMutableList()
        val result = ArrayList<InstagramPost>(posts.size)
        while (pending.isNotEmpty()) {
            val lastAuthor = result.lastOrNull()?.author
            val run = if (lastAuthor == null) 0 else result.takeLastWhile { it.author == lastAuthor }.size
            val index = if (run >= MaxAuthorRun) {
                (0 until minOf(AuthorLookAhead, pending.size)).firstOrNull { pending[it].author != lastAuthor } ?: 0
            } else {
                0
            }
            result += pending.removeAt(index)
        }
        return result
    }

    /**
     * Copy of the post without media URLs that have expired. Carousel items without any usable
     * media are removed. Returns null when nothing in the post can be shown any more.
     */
    private fun InstagramPost.withUsableMedia(now: Instant): InstagramPost? {
        val media = media_url?.takeIf { isUsable(it, now) }
        val thumbnail = thumbnail_url?.takeIf { isUsable(it, now) }
        val audio = audio_url?.takeIf { isUsable(it, now) }
        val items = children?.data?.mapNotNull { child ->
            val childMedia = child.media_url?.takeIf { isUsable(it, now) }
            val childThumbnail = child.thumbnail_url?.takeIf { isUsable(it, now) }
            if (childMedia == null && childThumbnail == null) null else child.copy(media_url = childMedia, thumbnail_url = childThumbnail)
        }
        val cleaned = copy(
            media_url = media,
            thumbnail_url = thumbnail,
            audio_url = audio,
            children = items?.takeIf { it.isNotEmpty() }?.let { InstagramChildrenWrapper(it) },
        )
        return cleaned.takeIf { it.coverUrl() != null || it.playableVideoUrl() != null }
    }
}

/** True for single-video posts (reels). */
fun InstagramPost.isVideoPost(): Boolean = media_type.equals("VIDEO", ignoreCase = true)

/** True for carousel posts. */
fun InstagramPost.isCarouselPost(): Boolean = media_type.equals("CAROUSEL_ALBUM", ignoreCase = true)

/** True when the carousel item is a video. */
fun InstagramMedia.isVideo(): Boolean = media_type.equals("VIDEO", ignoreCase = true)

/** Still image of a carousel item: the cover for videos, otherwise the image itself. */
fun InstagramMedia.stillUrl(): String? =
    (if (isVideo()) thumbnail_url else media_url)?.takeIf { it.isNotBlank() }

/**
 * Still image that represents the post: the cover of a video, the image of an image post, or the
 * first item of a carousel.
 */
fun InstagramPost.coverUrl(): String? = when {
    isVideoPost() -> thumbnail_url?.takeIf { it.isNotBlank() }
    else -> media_url?.takeIf { it.isNotBlank() }
        ?: children?.data?.firstNotNullOfOrNull { it.stillUrl() }
        ?: thumbnail_url?.takeIf { it.isNotBlank() }
}

/**
 * Video the app can play for the post: the video of a reel, or the first video of a carousel.
 * Null when Instagram withheld the file, which it does for videos with licensed music.
 */
fun InstagramPost.playableVideoUrl(): String? = when {
    isVideoPost() -> media_url?.takeIf { it.isNotBlank() }
    isCarouselPost() -> children?.data?.firstOrNull { it.isVideo() && !it.media_url.isNullOrBlank() }?.media_url
    else -> null
}

/**
 * Instagram's embedded player for the post. Since mid-2026 Instagram leaves the video file out of
 * the feed for many reels; the embedded player still plays them.
 */
fun InstagramPost.embedUrl(): String? = shortcode()?.let { "https://www.instagram.com/p/$it/embed/" }

/**
 * True when a video post plays in the app: from its video file, or through Instagram's embedded
 * player when the feed has no file for it.
 */
fun InstagramPost.playsInApp(): Boolean =
    playableVideoUrl() != null || (embedUrl() != null && (isVideoPost() || hasVideoChild()))

/** True when Instagram withholds the video file and the post plays through the embedded player. */
fun InstagramPost.needsEmbed(): Boolean = when {
    embedUrl() == null -> false
    isVideoPost() -> playableVideoUrl() == null
    isCarouselPost() -> children?.data.orEmpty().any { it.isVideo() && it.media_url.isNullOrBlank() }
    else -> false
}

private fun InstagramPost.hasVideoChild(): Boolean = children?.data.orEmpty().any { it.isVideo() }

/** Shortcode of the post from its permalink, such as "DRxyz123" for `/p/DRxyz123/`. */
fun InstagramPost.shortcode(): String? {
    // Gson leaves the field null when an entry has no permalink, despite the non-null type.
    val link: String = permalink ?: return null
    return InstagramCuration.ShortcodePattern.find(link)?.groupValues?.getOrNull(1)
}

/** Publication time of the post, or null when the timestamp cannot be read. */
fun InstagramPost.publishedAt(): Instant? = InstagramCuration.parseTimestamp(timestamp)
