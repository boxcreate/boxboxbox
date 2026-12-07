package com.f1tracker.ui.redesign.feed

import android.content.Context
import android.view.Gravity
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.f1tracker.data.instagram.InstagramCuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException

/**
 * Disk cache for reel video, shared by every reel player in the process.
 *
 * Entries are keyed by [InstagramCuration.cacheKey], so a video that was cached before a feed
 * update, which signs every URL again, is still found afterwards.
 */
@OptIn(UnstableApi::class)
internal object ReelMediaCache {
    /** Upper bound on the disk space used for reel video; least recently used files go first. */
    private const val MaxCacheBytes = 200L * 1024 * 1024

    /** Bytes fetched ahead for an upcoming reel: the first few seconds at Instagram's bitrates. */
    const val PrefetchBytes = 1_200_000L

    @Volatile
    private var cache: SimpleCache? = null

    private fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.applicationContext.cacheDir, "reel_video"),
            LeastRecentlyUsedCacheEvictor(MaxCacheBytes),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }
    }

    /** Data source that reads from the cache first and writes network reads into it. */
    fun dataSourceFactory(context: Context): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(
                DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(10_000)
                    .setReadTimeoutMs(15_000),
            )
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /**
     * Downloads the first [bytes] of [url] into the cache, so the reel starts without waiting for
     * the network. Network errors are ignored; cancelling the caller stops the download.
     */
    suspend fun prefetch(context: Context, url: String, bytes: Long = PrefetchBytes) = coroutineScope {
        val dataSpec = DataSpec.Builder()
            .setUri(url)
            .setKey(InstagramCuration.cacheKey(url))
            .setLength(bytes)
            .build()
        val writer = CacheWriter(dataSourceFactory(context).createDataSource(), dataSpec, null, null)
        val canceller = launch {
            try {
                awaitCancellation()
            } finally {
                writer.cancel()
            }
        }
        try {
            runInterruptible(Dispatchers.IO) { writer.cache() }
        } catch (e: IOException) {
            // Expired or unreachable files are skipped; the player reports them when they are opened.
        } finally {
            canceller.cancel()
        }
    }
}

/**
 * Downloads the given images into Coil's disk cache ahead of display, under the same keys that
 * [MediaImage] uses, so they appear without a network wait when scrolled to.
 */
internal fun prefetchImages(context: Context, urls: List<String>) {
    val loader = context.imageLoader
    urls.distinct().forEach { url ->
        loader.enqueue(
            ImageRequest.Builder(context)
                .data(url)
                .applyStableCacheKey(url)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .size(540, 675)
                .build(),
        )
    }
}

/** Uses [InstagramCuration.cacheKey] as the disk cache key for Instagram CDN images. */
internal fun ImageRequest.Builder.applyStableCacheKey(model: Any?): ImageRequest.Builder {
    val url = model as? String ?: return this
    return if (InstagramCuration.isInstagramCdn(url)) diskCacheKey(InstagramCuration.cacheKey(url)) else this
}

/**
 * One video player shared by every reel on a screen. Only the active item plays; switching items
 * replaces the media instead of creating another player, and reads go through [ReelMediaCache].
 *
 * The state properties are observable from composition: [loadedKey] is the cache key of the
 * loaded video, [firstFrameKey] becomes that key once its first frame is on screen, [failedKey] is
 * set when it could not be played, and [videoAspect] is the loaded video's width over height, or 0
 * while unknown.
 */
@Stable
@OptIn(UnstableApi::class)
internal class ReelPlayer(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(ReelMediaCache.dataSourceFactory(context)))
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 2_500,
                    /* maxBufferMs = */ 20_000,
                    /* bufferForPlaybackMs = */ 500,
                    /* bufferForPlaybackAfterRebufferMs = */ 1_500,
                )
                .build(),
        )
        .build()
        .apply { repeatMode = Player.REPEAT_MODE_ONE }

    var loadedKey by mutableStateOf<String?>(null)
        private set
    var firstFrameKey by mutableStateOf<String?>(null)
        private set
    var failedKey by mutableStateOf<String?>(null)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var videoAspect by mutableFloatStateOf(0f)
        private set

    /** Called with the cache key of a video that failed to play. */
    var onError: (String) -> Unit = {}

    private var resumeOnHostStart = false

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            firstFrameKey = loadedKey
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                videoAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            isBuffering = playbackState == Player.STATE_BUFFERING
        }

        override fun onPlayerError(error: PlaybackException) {
            val key = loadedKey ?: return
            failedKey = key
            isBuffering = false
            onError(key)
        }
    }

    init {
        player.addListener(listener)
    }

    /**
     * Plays [url], loading it unless it is already the loaded video. A video that failed is loaded
     * again, which also serves as the retry.
     */
    fun play(url: String, muted: Boolean) {
        val key = InstagramCuration.cacheKey(url)
        player.volume = if (muted) 0f else 1f
        if (key == loadedKey && failedKey != key) {
            player.playWhenReady = true
            return
        }
        loadedKey = key
        firstFrameKey = null
        failedKey = null
        videoAspect = 0f
        player.setMediaItem(MediaItem.Builder().setUri(url).setCustomCacheKey(key).build())
        player.prepare()
        player.playWhenReady = true
    }

    /** Stops playback and unloads the video, for items without one. */
    fun stop() {
        if (loadedKey == null) return
        player.stop()
        player.clearMediaItems()
        loadedKey = null
        firstFrameKey = null
        failedKey = null
        isBuffering = false
    }

    /** Pauses the loaded video and keeps its position. */
    fun pause() {
        player.playWhenReady = false
    }

    /** Resumes the loaded video. */
    fun resume() {
        if (loadedKey != null) player.playWhenReady = true
    }

    fun setMuted(muted: Boolean) {
        player.volume = if (muted) 0f else 1f
    }

    /** Pauses while the screen is in the background and remembers whether to resume. */
    fun onHostStopped() {
        resumeOnHostStart = player.playWhenReady
        player.playWhenReady = false
    }

    fun onHostStarted() {
        if (resumeOnHostStart) player.playWhenReady = true
        resumeOnHostStart = false
    }

    fun release() {
        player.removeListener(listener)
        player.release()
    }
}

/**
 * A [ReelPlayer] tied to the composition: released when it leaves, paused while the host is in
 * the background.
 */
@Composable
internal fun rememberReelPlayer(): ReelPlayer {
    val context = LocalContext.current
    val reelPlayer = remember { ReelPlayer(context.applicationContext) }
    DisposableEffect(reelPlayer) {
        onDispose { reelPlayer.release() }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, reelPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> reelPlayer.onHostStopped()
                Lifecycle.Event.ON_RESUME -> reelPlayer.onHostStarted()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reelPlayer
}

/**
 * Video surface bound to [reelPlayer], fitted to the frame or, with [crop], filling it. Compose it
 * only for the active item and draw the item's cover above it until [ReelPlayer.firstFrameKey]
 * matches, so no empty frame shows while loading. A texture view is used so the video is clipped
 * and moved with the surrounding Compose content, which a surface view is not.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun ReelSurface(
    reelPlayer: ReelPlayer,
    modifier: Modifier = Modifier,
    crop: Boolean = false,
) {
    val aspect = reelPlayer.videoAspect
    AndroidView(
        factory = { context ->
            val texture = TextureView(context)
            val content = AspectRatioFrameLayout(context).apply {
                addView(texture, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            reelPlayer.player.setVideoTextureView(texture)
            FrameLayout(context).apply {
                clipChildren = true
                addView(
                    content,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER),
                )
            }
        },
        update = { frame ->
            val content = frame.getChildAt(0) as AspectRatioFrameLayout
            content.resizeMode = if (crop) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            content.setAspectRatio(aspect)
        },
        onRelease = { frame ->
            val texture = (frame.getChildAt(0) as AspectRatioFrameLayout).getChildAt(0) as TextureView
            reelPlayer.player.clearVideoTextureView(texture)
        },
        modifier = modifier,
    )
}
