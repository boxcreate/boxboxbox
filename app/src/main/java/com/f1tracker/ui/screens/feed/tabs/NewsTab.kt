package com.f1tracker.ui.screens.feed.tabs

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.models.NewsArticle
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.EmptyState
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipVariant
import com.f1tracker.util.NewsCategorizer
import com.f1tracker.util.NewsCategory

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun NewsTab(
    articles: List<NewsArticle>,
    michromaFont: FontFamily,
    onNewsClick: (String?) -> Unit,
    listState: LazyListState,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    selectedFilter: String,
    onFilterSelected: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(bottom = 16.dp)
) {
    val pullRefreshState = rememberPullRefreshState(
        refreshing = isRefreshing,
        onRefresh = onRefresh
    )
    
    val tabs = listOf("ALL", "HEADLINES", "PADDOCK", "EXTRAS")
    
    val filteredArticles = remember(articles, selectedFilter) {
        when (selectedFilter) {
            "ALL" -> articles
            "HEADLINES" -> articles.filter { 
                val cat = NewsCategorizer.categorize(it.headline)
                cat == NewsCategory.NUCLEAR || cat == NewsCategory.MAJOR
            }
            "PADDOCK" -> articles.filter { 
                NewsCategorizer.categorize(it.headline) == NewsCategory.PADDOCK 
            }
            "EXTRAS" -> articles.filter { 
                val cat = NewsCategorizer.categorize(it.headline)
                cat == NewsCategory.OTHERS || cat == NewsCategory.HEADLINES
            }
            else -> articles
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pullRefresh(pullRefreshState)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "news-filters", contentType = "filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabs.forEach { tab ->
                        PillChip(
                            text = tab.lowercase().replaceFirstChar { it.uppercase() },
                            variant = if (selectedFilter == tab) PillChipVariant.Selected else PillChipVariant.Tonal,
                            role = Role.Tab,
                            onClick = { onFilterSelected(tab) }
                        )
                    }
                }
            }

            if (filteredArticles.isEmpty()) {
                item(key = "news-empty", contentType = "empty") {
                    EmptyState(
                        title = if (articles.isEmpty()) "Loading news" else "No stories",
                        message = if (articles.isEmpty()) {
                            "Stories appear here as soon as they load. Pull down to refresh."
                        } else {
                            "There are no stories in this category right now."
                        }
                    )
                }
            }

            items(
                filteredArticles.distinctBy { "${it.id}-${it.headline.hashCode()}" },
                key = { "news-${it.id}-${it.headline.hashCode()}" },
                contentType = { "article" }
            ) { article ->
                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                    com.f1tracker.ui.components.NewsCard(
                        article = article,
                        onNewsClick = onNewsClick,
                        showTag = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        
        PullRefreshIndicator(
            refreshing = isRefreshing,
            state = pullRefreshState,
            modifier = Modifier.align(Alignment.TopCenter),
            backgroundColor = BoxTheme.colors.tile,
            contentColor = BoxTheme.colors.pink
        )
    }
}
