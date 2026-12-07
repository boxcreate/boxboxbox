package com.f1tracker.util

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File

/** Why the system download service is holding a download instead of running it. */
enum class WaitReason {
    /** Queued; the service has not started it yet. */
    Queued,

    /** The phone holds large downloads until it is on Wi-Fi. */
    ForWifi,

    /** There is no connection; the download resumes when the phone is online. */
    ForNetwork,

    /** A network error interrupted the download; the service retries by itself. */
    Retrying,
}

sealed class DownloadState {
    object Idle : DownloadState()

    /** The download is queued or paused by the system for [reason]. */
    data class Waiting(val reason: WaitReason) : DownloadState()

    data class Downloading(val progress: Int) : DownloadState()
    data class Downloaded(val uri: Uri, val mimeType: String? = "application/vnd.android.package-archive") : DownloadState()
    data class Error(val message: String) : DownloadState()
}

/**
 * Downloads the update package through the system download service and reports its state.
 *
 * Some phones queue or pause a download before it runs (for example until the phone is on Wi-Fi);
 * those periods are reported as [DownloadState.Waiting] rather than as 0 % progress. Cancelling
 * the collecting coroutine removes the download from the system queue.
 */
class ApkDownloader(private val context: Context) {

    private val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun download(url: String, fileName: String = "BOXBOXBOX-F1-update.apk"): Flow<DownloadState> = flow {
        emit(DownloadState.Waiting(WaitReason.Queued))

        // Delete an earlier copy so the new file keeps its name.
        try {
            val file = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), fileName)
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            // The system renames the new file instead.
        }

        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle("BOX BOX BOX update")
            .setDescription("Downloading the new version")
            .setMimeType(APK_MIME_TYPE)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            .setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE)

        val downloadId = downloadManager.enqueue(request)
        android.util.Log.d(TAG, "Download started with ID: $downloadId")

        var completed = false
        try {
            while (true) {
                val step = poll(downloadId, fileName)
                emit(step)
                if (step is DownloadState.Downloaded) {
                    completed = true
                    break
                }
                if (step is DownloadState.Error) break
                delay(POLL_INTERVAL_MS)
            }
        } finally {
            // A cancelled or failed download is removed so it does not finish in the background.
            if (!completed) downloadManager.remove(downloadId)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Reads the current state of [downloadId] from the system download service. */
    private fun poll(downloadId: Long, fileName: String): DownloadState {
        downloadManager.query(DownloadManager.Query().setFilterById(downloadId)).use { cursor ->
            if (!cursor.moveToFirst()) return DownloadState.Error("Download cancelled")
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> downloaded(downloadId, fileName)
                DownloadManager.STATUS_FAILED -> {
                    val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    android.util.Log.e(TAG, "Download failed, reason $reason")
                    DownloadState.Error("Download failed")
                }
                DownloadManager.STATUS_PAUSED -> {
                    val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    DownloadState.Waiting(pauseReason(reason))
                }
                DownloadManager.STATUS_RUNNING -> {
                    val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    DownloadState.Downloading(if (total > 0) (done * 100 / total).toInt().coerceIn(0, 99) else 0)
                }
                else -> DownloadState.Waiting(WaitReason.Queued)
            }
        }
    }

    private fun downloaded(downloadId: Long, fileName: String): DownloadState {
        val uri = downloadManager.getUriForDownloadedFile(downloadId)
        if (uri != null) {
            android.util.Log.d(TAG, "Download URI: $uri")
            return DownloadState.Downloaded(uri, downloadManager.getMimeTypeForDownloadedFile(downloadId))
        }
        // Fall back to the file path when the service returns no URI.
        val file = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), fileName)
        if (!file.exists()) return DownloadState.Error("Failed to get download URI")
        val fileUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            Uri.fromFile(file)
        }
        return DownloadState.Downloaded(fileUri)
    }

    fun installApk(uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            intent.setDataAndType(uri, APK_MIME_TYPE)
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private companion object {
        const val TAG = "ApkDownloader"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val POLL_INTERVAL_MS = 250L

        fun pauseReason(reason: Int): WaitReason = when (reason) {
            DownloadManager.PAUSED_QUEUED_FOR_WIFI -> WaitReason.ForWifi
            DownloadManager.PAUSED_WAITING_FOR_NETWORK -> WaitReason.ForNetwork
            DownloadManager.PAUSED_WAITING_TO_RETRY -> WaitReason.Retrying
            else -> WaitReason.Queued
        }
    }
}
