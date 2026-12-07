package com.f1tracker.ui.redesign.feed

/** Filter chips of the Feed screen, in display order. */
enum class FeedFilter(val label: String, val analyticsName: String) {
    Latest("Latest", "latest"),
    Games("Games", "games"),
    Social("Social", "social"),
    News("News", "news"),
    Videos("Videos", "videos"),
    Podcasts("Podcasts", "podcasts"),
}
