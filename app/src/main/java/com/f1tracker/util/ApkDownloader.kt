package com.f1tracker.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Why the download has no progress to show yet. */
enum class WaitReason {
    /** Connecting, or waiting for the server to start sending the file. */
    Connecting,

    /** An attempt failed; the next one starts shortly. */
    Retrying,
}

sealed class DownloadState {
    object Idle : DownloadState()

    /** No bytes are arriving yet, for [reason]. */
    data class Waiting(val reason: WaitReason) : DownloadState()

    data class Downloading(val progress: Int) : DownloadState()
    data class Downloaded(val uri: Uri) : DownloadState()
    data class Error(val message: String) : DownloadState()
}

/**
 * Downloads the update package inside the app and hands it to the system installer.
 *
 * The file is fetched with the app's own HTTP client into the app's cache, rather than through the
 * system download service: on some phones that service stops a download job after a few seconds
 * without data and starts it again, so a server that is slow to answer is never reached. Long
 * timeouts and a few retries cover slow networks. Cancelling the collecting coroutine stops the
 * transfer and deletes the partial file.
 */
class ApkDownloader(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun download(url: String): Flow<DownloadState> = flow {
        val dir = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }
        // Earlier packages are no longer needed once a new download starts.
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, FILE_NAME)
        val partial = File(dir, "$FILE_NAME.part")

        var attempt = 1
        while (true) {
            emit(DownloadState.Waiting(WaitReason.Connecting))
            try {
                fetch(url, partial) { percent -> emit(DownloadState.Downloading(percent)) }
                if (!partial.renameTo(target)) throw IOException("Could not save the update")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
                emit(DownloadState.Downloaded(uri))
                return@flow
            } catch (e: CancellationException) {
                partial.delete()
                throw e
            } catch (e: IOException) {
                partial.delete()
                android.util.Log.w(TAG, "Download attempt $attempt failed", e)
                if (attempt >= MAX_ATTEMPTS) {
                    emit(DownloadState.Error(e.message ?: "Download failed"))
                    return@flow
                }
                emit(DownloadState.Waiting(WaitReason.Retrying))
                delay(RETRY_DELAY_MS * attempt)
                attempt++
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Streams [url] into [file], reporting whole percentages through [onProgress]. */
    private suspend fun fetch(url: String, file: File, onProgress: suspend (Int) -> Unit) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "BOXBOXBOX/2.0 (Android)")
            .build()
        val call = client.newCall(request)
        val response = call.await()
        try {
            if (!response.isSuccessful) throw IOException("Server answered ${response.code}")
            val body = response.body ?: throw IOException("Empty response")
            val total = body.contentLength()
            var done = 0L
            var reported = -1
            onProgress(0)
            body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt().coerceIn(0, 99)
                            if (percent != reported) {
                                reported = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("The download ended early")
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } finally {
            response.close()
        }
    }

    /** Starts the system installer for a downloaded package. */
    fun installApk(uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            intent.setDataAndType(uri, APK_MIME_TYPE)
            context.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Could not open the installer", e)
        }
    }

    private companion object {
        const val TAG = "ApkDownloader"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val UPDATE_DIR = "updates"
        const val FILE_NAME = "boxboxbox-update.apk"
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 3_000L
        const val BUFFER_SIZE = 64 * 1024
    }
}

/** Runs the call without blocking; cancelling the coroutine cancels the request. */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response) { response.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) continuation.resumeWithException(e)
        }
    })
}
