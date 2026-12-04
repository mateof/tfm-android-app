package com.mateof.tfm.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mateof.tfm.data.offline.OfflineTrack
import com.mateof.tfm.playback.QueueTrack
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Saves one track on the phone for offline listening. With "convertir" on and
 * a server with FFmpeg it asks for the MP3 version (smaller, plays anywhere);
 * a 501 from a -lite image falls back to the original file.
 */
class OfflineDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val deps = EntryPointAccessors.fromApplication(context.applicationContext, WorkEntryPoint::class.java)
    private val notificationId = id.hashCode()

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(inputData.getString(KEY_TITLE) ?: "", 0, -1)

    private fun foreground(title: String, done: Long, total: Long): ForegroundInfo {
        val n = Notifications.progress(applicationContext, Notifications.TRANSFERS, "Guardando sin conexión", title, done, total)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(notificationId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, n)
    }

    /** The total size from `Content-Range: bytes a-b/total`, when the server sent one. */
    private fun documentSize(r: okhttp3.Response): Long? =
        r.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val key = inputData.getString(KEY_KEY) ?: return@withContext Result.failure()
        val store = deps.offlineStore()
        if (store.has(key)) return@withContext Result.success()
        val title = inputData.getString(KEY_TITLE) ?: "Pista"
        val original = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val transcoded = inputData.getString(KEY_TRANSCODED_URL)
        runCatching { setForeground(foreground(title, 0, -1)) }

        val client = deps.okHttp().newBuilder().readTimeout(10, TimeUnit.MINUTES).build()
        val urls = listOfNotNull(transcoded, original)
        for (url in urls) {
            val response = runCatching { client.newCall(Request.Builder().url(url).build()).execute() }.getOrNull()
                ?: return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
            response.use { r ->
                if (r.code == 501 && url == transcoded) return@use // no FFmpeg: try the original
                if (!r.isSuccessful) return@withContext if (r.code >= 500 && runAttemptCount < 3) Result.retry() else Result.failure()
                val body = r.body ?: return@withContext Result.failure()
                val ext = if (url == transcoded) "mp3" else (inputData.getString(KEY_FILE_NAME)?.substringAfterLast('.', "") ?: "").ifBlank { "audio" }
                val target = store.fileFor(key, ext)
                val tmp = java.io.File(target.path + ".part")
                // A file the server is still fetching from Telegram comes in 206 pieces;
                // Content-Range carries the real size, so ask for the rest piece by piece.
                val total = documentSize(r) ?: body.contentLength()
                var done = 0L
                var last = 0L
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    fun copy(input: java.io.InputStream) {
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - last > 700) { last = now; setForegroundAsync(foreground(title, done, total)) }
                        }
                    }
                    body.byteStream().use(::copy)
                    while (r.code == 206 && total > 0 && done < total) {
                        val before = done
                        val piece = runCatching { client.newCall(Request.Builder().url(url).header("Range", "bytes=$done-").build()).execute() }.getOrNull()
                        if (piece == null) {
                            tmp.delete()
                            return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
                        }
                        piece.use { next ->
                            if (next.code != 206 || next.body == null) {
                                tmp.delete()
                                return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
                            }
                            next.body!!.byteStream().use(::copy)
                        }
                        if (done == before) {
                            tmp.delete()
                            return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
                        }
                    }
                }
                tmp.renameTo(target)
                store.add(
                    OfflineTrack(
                        key = key,
                        title = title,
                        artist = inputData.getString(KEY_ARTIST),
                        channelId = inputData.getString(KEY_CHANNEL),
                        fileId = inputData.getString(KEY_FILE),
                        channelName = inputData.getString(KEY_CHANNEL_NAME),
                        fileName = inputData.getString(KEY_FILE_NAME),
                        file = target.name,
                        size = target.length()
                    )
                )
                return@withContext Result.success()
            }
        }
        Result.failure()
    }

    companion object {
        const val TAG = "tfm-offline"
        private const val KEY_KEY = "key"
        private const val KEY_URL = "url"
        private const val KEY_TRANSCODED_URL = "transcodedUrl"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_CHANNEL = "channelId"
        private const val KEY_FILE = "fileId"
        private const val KEY_CHANNEL_NAME = "channelName"
        private const val KEY_FILE_NAME = "fileName"

        fun enqueue(context: Context, tracks: List<QueueTrack>, transcodedUrl: (QueueTrack) -> String?) {
            val wm = WorkManager.getInstance(context)
            tracks.filter { it.mediaId.startsWith("channel:") || it.mediaId.startsWith("local:") }.forEach { t ->
                val req = OneTimeWorkRequestBuilder<OfflineDownloadWorker>()
                    .setInputData(
                        Data.Builder()
                            .putString(KEY_KEY, t.mediaId)
                            .putString(KEY_URL, t.url)
                            .putString(KEY_TRANSCODED_URL, transcodedUrl(t))
                            .putString(KEY_TITLE, t.title)
                            .putString(KEY_ARTIST, t.artist)
                            .putString(KEY_CHANNEL, t.channelId)
                            .putString(KEY_FILE, t.fileId)
                            .putString(KEY_CHANNEL_NAME, t.channelName)
                            .putString(KEY_FILE_NAME, t.fileName)
                            .build()
                    )
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .addTag(TAG)
                    .build()
                wm.enqueueUniqueWork("offline:${t.mediaId}", ExistingWorkPolicy.KEEP, req)
            }
        }
    }
}
