package com.f1tracker.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.instagram.InstagramCuration
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.data.repository.F1Repository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject

/**
 * Reels for the reels player.
 *
 * The list combines the reels file with the videos of the mixed feed file, so every reel shown on
 * the Social page can be opened here, and is curated by [InstagramCuration.curateReels]: reels
 * that play in the app first, newest first, then reels that only open in Instagram.
 */
@HiltViewModel
class ReelsViewModel @Inject constructor(
    private val repository: F1Repository
) : ViewModel() {

    private val _reels = MutableStateFlow<List<InstagramPost>>(emptyList())
    val reels: StateFlow<List<InstagramPost>> = _reels.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    /** True when the last load returned nothing because both feed files failed to load. */
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    init {
        fetchReels()
    }

    /**
     * Loads both feed files and curates them into the reel list.
     *
     * @param forceRefresh Bypasses the repository and HTTP caches, for pull-to-refresh and retries.
     */
    fun fetchReels(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            if (forceRefresh) _isRefreshing.value = true
            if (_reels.value.isEmpty()) _isLoading.value = true

            val reelsResult = async { repository.getInstagramReels(forceRefresh = forceRefresh) }
            val feedResult = async { repository.getInstagramFeed(forceRefresh = forceRefresh) }
            val reelPosts = reelsResult.await()
            val feedPosts = feedResult.await()

            if (reelPosts.isFailure && feedPosts.isFailure) {
                android.util.Log.e("ReelsViewModel", "Failed to fetch reels", reelPosts.exceptionOrNull())
                _loadFailed.value = _reels.value.isEmpty()
            } else {
                // The reels file comes first so its entries win when both files list a reel.
                val combined = reelPosts.getOrDefault(emptyList()) + feedPosts.getOrDefault(emptyList())
                val curated = withContext(Dispatchers.Default) { InstagramCuration.curateReels(combined, Instant.now()) }
                if (curated.isNotEmpty() || _reels.value.isEmpty()) _reels.value = curated
                _loadFailed.value = false
            }

            _isLoading.value = false
            _isRefreshing.value = false
        }
    }

    /** Reloads both feed files, bypassing caches. */
    fun refresh() {
        fetchReels(forceRefresh = true)
    }

    // Error-triggered refreshes run at most once every two minutes.
    private var lastErrorRefresh: Long = 0
    private val errorRefreshCooldownMs = 2 * 60 * 1000L

    /**
     * Called when a video fails to play. Reloads the feed files, whose URLs are signed again on every
     * update, unless a reload ran in the last two minutes.
     */
    fun onVideoError() {
        val now = System.currentTimeMillis()
        if (now - lastErrorRefresh > errorRefreshCooldownMs && !_isRefreshing.value) {
            android.util.Log.d("ReelsViewModel", "Video error detected, refreshing reels data")
            lastErrorRefresh = now
            fetchReels(forceRefresh = true)
        }
    }
}
