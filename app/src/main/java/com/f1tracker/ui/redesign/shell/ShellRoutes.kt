package com.f1tracker.ui.redesign.shell

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.components.BoxDestination
import com.f1tracker.ui.redesign.feed.FeedFilter
import com.f1tracker.ui.redesign.round.RoundTab
import java.util.regex.Pattern

/** Screen pushed over the tab content. The header shows a back button while one is open. */
sealed interface DetailRoute {
    /** Identifier used for saveable state; unique for a route's arguments. */
    val key: String

    /** Round page of a Grand Prix. */
    data class Round(val season: String, val round: String, val tab: RoundTab = RoundTab.RACE) : DetailRoute {
        override val key: String get() = "round/$season/$round/${tab.name}"
    }

    /** Circuit page of a Grand Prix. */
    data class Circuit(val season: String, val round: String) : DetailRoute {
        override val key: String get() = "circuit/$season/$round"
    }

    /** Vertical reels player, optionally starting at [startPermalink]. */
    data class Reels(val startPermalink: String?) : DetailRoute {
        override val key: String get() = "reels"
    }

    /** Episode list of one podcast show, identified by its name. */
    data class Podcast(val name: String) : DetailRoute {
        override val key: String get() = "podcast/$name"
    }
}

private const val FieldSeparator = "\u001F"

private fun DetailRoute.encode(): String = when (this) {
    is DetailRoute.Round -> listOf("round", season, round, tab.name)
    is DetailRoute.Circuit -> listOf("circuit", season, round)
    is DetailRoute.Reels -> listOf("reels", startPermalink.orEmpty())
    is DetailRoute.Podcast -> listOf("podcast", name)
}.joinToString(FieldSeparator)

private fun decodeRoute(value: String): DetailRoute? {
    val parts = value.split(FieldSeparator)
    return when (parts.firstOrNull()) {
        "round" -> if (parts.size == 4) {
            DetailRoute.Round(
                season = parts[1],
                round = parts[2],
                tab = RoundTab.entries.firstOrNull { it.name == parts[3] } ?: RoundTab.RACE,
            )
        } else {
            null
        }
        "circuit" -> if (parts.size == 3) DetailRoute.Circuit(parts[1], parts[2]) else null
        "reels" -> DetailRoute.Reels(parts.getOrNull(1)?.takeIf { it.isNotEmpty() })
        "podcast" -> parts.getOrNull(1)?.let { DetailRoute.Podcast(it) }
        else -> null
    }
}

/** Saves the detail back stack across configuration changes and process death. */
internal val DetailStackSaver: Saver<SnapshotStateList<DetailRoute>, ArrayList<String>> = Saver(
    save = { stack -> ArrayList(stack.map { it.encode() }) },
    restore = { saved -> mutableStateListOf<DetailRoute>().apply { addAll(saved.mapNotNull(::decodeRoute)) } },
)

/**
 * Saves the episode shown in the mini player. The description is truncated to keep the saved
 * state small; the player only displays its first lines.
 */
internal val EpisodeSaver: Saver<PodcastEpisode?, ArrayList<String>> = Saver(
    save = { episode ->
        episode?.let {
            arrayListOf(it.title, it.description.take(2000), it.audioUrl, it.duration, it.publishedDate, it.imageUrl)
        }
    },
    restore = { saved ->
        if (saved.size == 6) {
            PodcastEpisode(
                title = saved[0],
                description = saved[1],
                audioUrl = saved[2],
                duration = saved[3],
                publishedDate = saved[4],
                imageUrl = saved[5],
            )
        } else {
            null
        }
    },
)

/** Tab, and optionally a feed filter, that a deep link or notification opens. */
internal data class TabTarget(val destination: BoxDestination, val feedFilter: FeedFilter? = null)

/**
 * Maps a `target_tab` value from a notification to a destination. Accepts the names used before
 * the redesign (HOME, SCHEDULE, FEED, STANDINGS, LIVE, NEWS) as well as the current tab names.
 */
internal fun resolveTargetTab(name: String): TabTarget? = when (name.trim().lowercase()) {
    "home", "today" -> TabTarget(BoxDestination.Today)
    "schedule", "calendar" -> TabTarget(BoxDestination.Calendar)
    "live" -> TabTarget(BoxDestination.Live)
    "standings" -> TabTarget(BoxDestination.Standings)
    "feed", "latest" -> TabTarget(BoxDestination.Feed, FeedFilter.Latest)
    "news" -> TabTarget(BoxDestination.Feed, FeedFilter.News)
    "social", "instagram" -> TabTarget(BoxDestination.Feed, FeedFilter.Social)
    "videos", "video" -> TabTarget(BoxDestination.Feed, FeedFilter.Videos)
    "podcasts", "podcast", "audio" -> TabTarget(BoxDestination.Feed, FeedFilter.Podcasts)
    "games", "game", "hotlap" -> TabTarget(BoxDestination.Feed, FeedFilter.Games)
    else -> null
}

/** Screen names reported to analytics; they match the names logged before the redesign. */
internal fun BoxDestination.analyticsName(): String = when (this) {
    BoxDestination.Today -> "home"
    BoxDestination.Live -> "live"
    BoxDestination.Calendar -> "schedule"
    BoxDestination.Standings -> "standings"
    BoxDestination.Feed -> "feed"
}

internal fun DetailRoute.analyticsName(): String = when (this) {
    is DetailRoute.Round -> "round"
    is DetailRoute.Circuit -> "circuit"
    is DetailRoute.Reels -> "reels"
    is DetailRoute.Podcast -> "podcast"
}

private val YouTubeIdPattern: Pattern = Pattern.compile(
    "(?<=watch\\?v=|/videos/|embed\\/|youtu.be\\/|\\/v\\/|\\/e\\/|watch\\?v%3D|watch\\?feature=player_embedded&v=|%2Fvideos%2F|embed%2F|youtu.be%2F|%2Fv%2F)[^#\\&\\?\\n]*",
)

/** Returns the YouTube video id contained in [url], or null when it is not a YouTube link. */
internal fun youTubeVideoId(url: String): String? {
    val matcher = YouTubeIdPattern.matcher(url)
    return if (matcher.find()) matcher.group().takeIf { it.isNotBlank() } else null
}
