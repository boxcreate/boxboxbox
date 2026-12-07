package com.f1tracker.ui.screens.feed.tabs

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.models.F1Video
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.EmptyState
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipVariant
import com.f1tracker.ui.screens.feed.components.cards.VideoCard

@Composable
fun VideosTab(
    videos: List<F1Video>,
    michromaFont: FontFamily,
    onVideoClick: (String) -> Unit,
    listState: LazyListState,
    selectedFilter: String,
    onFilterSelected: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(bottom = 16.dp)
) {
    val availableFilters = listOf("Hot", "Latest", "Highlights", "Popular", "Official")
    
    val filteredVideos = remember(videos, selectedFilter) {
        when (selectedFilter) {
            "Hot" -> videos
            "Latest" -> videos.sortedByDescending { 
                try {
                    java.time.Instant.parse(it.publishedDate)
                } catch (e: Exception) {
                    java.time.Instant.EPOCH
                }
            }
            "Highlights" -> {
                val strictHighlightPattern = Regex(
                    "^(Race|FP1|FP2|FP3|Qualifying|Sprint|Sprint Qualifying)\\s+Highlights",
                    RegexOption.IGNORE_CASE
                )
                val exclusionPatterns = listOf(
                    Regex("#shorts", RegexOption.IGNORE_CASE),
                    Regex("react", RegexOption.IGNORE_CASE),
                    Regex("interview", RegexOption.IGNORE_CASE),
                    Regex("debrief", RegexOption.IGNORE_CASE),
                    Regex("press conference", RegexOption.IGNORE_CASE),
                    Regex("\\bF2\\b", RegexOption.IGNORE_CASE),
                    Regex("\\bF3\\b", RegexOption.IGNORE_CASE),
                    Regex("Formula 2", RegexOption.IGNORE_CASE),
                    Regex("Formula 3", RegexOption.IGNORE_CASE)
                )
                
                videos.filter { video ->
                    val isHighlight = strictHighlightPattern.containsMatchIn(video.title)
                    val isExcluded = exclusionPatterns.any { it.containsMatchIn(video.title) }
                    isHighlight && !isExcluded
                }.sortedByDescending {
                    try {
                        java.time.Instant.parse(it.publishedDate)
                    } catch (e: Exception) {
                        java.time.Instant.EPOCH
                    }
                }
            }
            "Popular" -> {
                val now = java.time.Instant.now()
                val sorted = videos.sortedByDescending { video ->
                    val randomFactor = 0.85 + (Math.random() * 0.30)
                    val f1Weight = if (video.channelTitle == "FORMULA 1") 0.6 else 1.0
                    
                    val hoursAge = try {
                        val publishTime = java.time.Instant.parse(video.publishedDate)
                        java.time.Duration.between(publishTime, now).toHours().toDouble()
                    } catch (e: Exception) { 8760.0 }
                    
                    val decayHalfLifeHours = if (video.channelTitle == "FORMULA 1") 4380.0 else 8760.0
                    val ageFactor = Math.exp(-hoursAge / decayHalfLifeHours)
                    
                    video.viewCount * randomFactor * f1Weight * ageFactor
                }
                val diversified = mutableListOf<F1Video>()
                val pending = sorted.toMutableList()
                while (pending.isNotEmpty()) {
                    val candidate = pending.firstOrNull { video ->
                        val recentChannels = diversified.takeLast(5).map { it.channelTitle }
                        recentChannels.count { it == video.channelTitle } < 3
                    } ?: pending.first()
                    diversified.add(candidate)
                    pending.remove(candidate)
                }
                diversified
            }
            "Official" -> videos.filter { it.channelTitle == "FORMULA 1" }
                .sortedByDescending { it.viewCount }
            else -> videos
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "video-filters", contentType = "filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableFilters.forEach { filter ->
                    PillChip(
                        text = filter,
                        variant = if (selectedFilter == filter) PillChipVariant.Selected else PillChipVariant.Tonal,
                        role = Role.Tab,
                        onClick = { onFilterSelected(filter) }
                    )
                }
            }
        }

        item(key = "video-count", contentType = "count") {
            Text(
                text = if (filteredVideos.size == 1) "1 video" else "${filteredVideos.size} videos",
                modifier = Modifier.padding(horizontal = 20.dp),
                style = BoxTheme.type.caption,
                color = BoxTheme.colors.text3
            )
        }

        if (filteredVideos.isEmpty()) {
            item(key = "video-empty", contentType = "empty") {
                EmptyState(
                    title = if (videos.isEmpty()) "Loading videos" else "No videos",
                    message = if (videos.isEmpty()) {
                        "Videos appear here as soon as they load."
                    } else {
                        "There are no videos for this filter right now."
                    }
                )
            }
        }

        items(
            filteredVideos.distinctBy { it.videoId },
            key = { "video-${it.videoId}" },
            contentType = { "video" }
        ) { video ->
            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                VideoCard(
                    video = video,
                    michromaFont = michromaFont,
                    onVideoClick = onVideoClick
                )
            }
        }
    }
}
