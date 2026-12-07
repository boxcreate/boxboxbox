package com.f1tracker.ui.redesign.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

/**
 * Plays team radio clips and live audio streams through one ExoPlayer instance.
 * Only one item plays at a time; starting another item stops the current one.
 */
class AudioClipPlayer(context: Context) {

    private val player: ExoPlayer = ExoPlayer.Builder(context).build()

    /** URL of the item that is loaded, or null when nothing is loaded. */
    var currentUrl by mutableStateOf<String?>(null)
        private set

    /** True while audio is audible. */
    var isPlaying by mutableStateOf(false)
        private set

    /** Playback position of the current item as a fraction from 0 to 1; 0 for live streams. */
    var progress by mutableFloatStateOf(0f)
        private set

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    progress = 0f
                    isPlaying = false
                    currentUrl = null
                    player.seekTo(0)
                    player.pause()
                }
            }
        })
    }

    /**
     * Starts [url], or pauses and resumes it when it is already the loaded item. [startMs] and
     * [endMs] trim a clip to its spoken part.
     */
    fun toggle(url: String, startMs: Long = 0L, endMs: Long? = null) {
        if (currentUrl == url) {
            if (player.isPlaying) player.pause() else player.play()
            return
        }
        currentUrl = url
        progress = 0f
        val item = MediaItem.Builder().setUri(url).apply {
            if (url.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8)
            if (startMs > 0L || endMs != null) {
                setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs.coerceAtLeast(0L))
                        .apply { if (endMs != null && endMs > startMs) setEndPositionMs(endMs) }
                        .build(),
                )
            }
        }.build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
    }

    /** Returns true when [url] is the loaded item and is playing. */
    fun isPlaying(url: String): Boolean = currentUrl == url && isPlaying

    /** Stops playback and unloads the current item. */
    fun stop() {
        player.stop()
        player.clearMediaItems()
        currentUrl = null
        isPlaying = false
        progress = 0f
    }

    /** Releases the underlying player. The instance cannot be used afterwards. */
    fun release() {
        player.release()
    }

    internal fun updateProgress() {
        val duration = player.duration
        progress = if (duration > 0) (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
    }
}

/** Remembers an [AudioClipPlayer] for the current composition and releases it when it leaves. */
@Composable
fun rememberAudioClipPlayer(): AudioClipPlayer {
    val context = LocalContext.current
    val audio = remember { AudioClipPlayer(context.applicationContext) }
    DisposableEffect(audio) {
        onDispose { audio.release() }
    }
    LaunchedEffect(audio.isPlaying) {
        while (audio.isPlaying) {
            audio.updateProgress()
            delay(200)
        }
    }
    return audio
}
