package com.mateof.tfm.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mateof.tfm.core.ApiException
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.data.api.FilesApi
import com.mateof.tfm.data.api.LocalApi
import com.mateof.tfm.util.Uploads
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WorkEntryPoint {
    fun filesApi(): FilesApi
    fun localApi(): LocalApi
    fun offlineStore(): com.mateof.tfm.data.offline.OfflineStore
    fun prefs(): com.mateof.tfm.data.prefs.ServerPreferences
    fun okHttp(): okhttp3.OkHttpClient
    fun mediaUrls(): com.mateof.tfm.data.repo.MediaUrls
}

/** Where an upload from the device goes. */
data class UploadTarget(val channelId: String?, val path: String, val label: String) {
    val isChannel: Boolean get() = channelId != null
}

/**
 * Sends one file from the device to the server, as a foreground job with a
 * progress notification: it survives leaving the screen, closing the app and
 * short network drops (WorkManager retries it).
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val deps = EntryPointAccessors.fromApplication(context.applicationContext, WorkEntryPoint::class.java)
    private val notificationId = id.hashCode()

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foreground(inputData.getString(KEY_NAME) ?: "Fichero", 0, -1)

    private fun foreground(name: String, done: Long, total: Long): ForegroundInfo {
        val n = Notifications.progress(applicationContext, Notifications.TRANSFERS, "Subiendo $name", inputData.getString(KEY_LABEL), done, total)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(notificationId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, n)
    }

    override suspend fun doWork(): Result {
        val uri = inputData.getString(KEY_URI)?.let(Uri::parse) ?: return Result.failure()
        val channelId = inputData.getString(KEY_CHANNEL)
        val path = inputData.getString(KEY_PATH) ?: "/"
        val picked = runCatching { Uploads.describe(applicationContext, uri) }.getOrElse { return Result.failure() }
        runCatching { setForeground(foreground(picked.name, 0, picked.size)) }

        var lastShown = 0L
        val body = object : RequestBody() {
            override fun contentType(): MediaType? = (picked.mimeType ?: "application/octet-stream").toMediaTypeOrNull()
            override fun contentLength(): Long = picked.size
            override fun writeTo(sink: BufferedSink) {
                applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                    val source = input.source()
                    var sent = 0L
                    val buffer = okio.Buffer()
                    while (true) {
                        val read = source.read(buffer, 64 * 1024)
                        if (read == -1L) break
                        sink.write(buffer, read)
                        sent += read
                        val now = System.currentTimeMillis()
                        if (now - lastShown > 700) {
                            lastShown = now
                            setForegroundAsync(foreground(picked.name, sent, picked.size))
                            setProgressAsync(workDataOf(KEY_DONE to sent, KEY_TOTAL to picked.size))
                        }
                    }
                } ?: throw java.io.IOException("Cannot open $uri")
            }
        }
        val part = MultipartBody.Part.createFormData("file", picked.name, body)
        return try {
            if (channelId != null) {
                apiCallNullable { deps.filesApi().upload(channelId, part, path.toRequestBody("text/plain".toMediaType())) }
            } else {
                apiCallNullable { deps.localApi().upload(part, path.trim('/').ifBlank { null }?.toRequestBody("text/plain".toMediaType())) }
            }
            Notifications.finished(applicationContext, Notifications.TRANSFERS, notificationId, "Subido: ${picked.name}",
                if (channelId != null) "El servidor lo está enviando a Telegram" else inputData.getString(KEY_LABEL))
            Result.success()
        } catch (e: ApiException) {
            // 4xx will not get better by retrying.
            if ((e.httpStatus ?: 500) in 400..499) {
                Notifications.finished(applicationContext, Notifications.TRANSFERS, notificationId, "No se pudo subir ${picked.name}", e.message)
                Result.failure()
            } else retryOrFail(picked.name)
        } catch (e: java.io.IOException) {
            retryOrFail(picked.name)
        }
    }

    private fun retryOrFail(name: String): Result =
        if (runAttemptCount < 4) Result.retry() else {
            Notifications.finished(applicationContext, Notifications.TRANSFERS, notificationId, "No se pudo subir $name", "Sin conexión con el servidor")
            Result.failure()
        }

    companion object {
        const val TAG = "tfm-upload"
        private const val KEY_URI = "uri"
        private const val KEY_NAME = "name"
        private const val KEY_CHANNEL = "channelId"
        private const val KEY_PATH = "path"
        private const val KEY_LABEL = "label"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"

        /** Queues one background upload per file. */
        fun enqueue(context: Context, uris: List<Uri>, target: UploadTarget) {
            val wm = WorkManager.getInstance(context)
            uris.forEach { uri ->
                val name = runCatching { Uploads.describe(context, uri).name }.getOrDefault("Fichero")
                val req = OneTimeWorkRequestBuilder<UploadWorker>()
                    .setInputData(
                        Data.Builder()
                            .putString(KEY_URI, uri.toString())
                            .putString(KEY_NAME, name)
                            .putString(KEY_CHANNEL, target.channelId)
                            .putString(KEY_PATH, target.path)
                            .putString(KEY_LABEL, target.label)
                            .build()
                    )
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .addTag(TAG)
                    .build()
                wm.enqueueUniqueWork("upload:$uri", ExistingWorkPolicy.KEEP, req)
            }
        }
    }
}
