package com.mateof.tfm.work

import android.content.ContentUris
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.data.prefs.BackupSettings
import com.mateof.tfm.util.PickedFile
import com.mateof.tfm.util.Uploads
import dagger.hilt.android.EntryPointAccessors
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.withLock

/**
 * Copies new photos (and videos) of the camera roll to a channel, like a
 * cloud photo backup. It remembers the date of the last item it sent, so each
 * run only picks up what is new, and stops at the first failure to retry later
 * from the same point.
 */
class CameraBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val deps = EntryPointAccessors.fromApplication(context.applicationContext, WorkEntryPoint::class.java)

    private data class Item(val uri: Uri, val name: String, val size: Long, val mime: String?, val addedMs: Long)

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(0, 0)

    private fun foreground(done: Int, total: Int): ForegroundInfo {
        val n = Notifications.progress(
            applicationContext, Notifications.BACKUP, "Copia de la cámara",
            if (total > 0) "$done de $total" else "Buscando fotos nuevas…", done.toLong(), total.toLong()
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, n)
    }

    // The hourly run and "Copiar ahora" may overlap; one at a time, or both send the same photos.
    override suspend fun doWork(): Result = RUN_LOCK.withLock { backup() }

    private suspend fun backup(): Result {
        val prefs = deps.prefs()
        prefs.awaitLoaded()
        val settings = prefs.readBackup()
        val channelId = settings.channelId
        if (!settings.enabled || channelId == null || !prefs.current.configured) return Result.success()

        val items = newItems(settings)
        android.util.Log.i("CameraBackup", "since=${settings.since} new=${items.size}")
        if (items.isEmpty()) {
            // Keep the count of the last copy that sent something; only the check time moves.
            prefs.saveBackup { it.copy(lastRun = System.currentTimeMillis()) }
            return Result.success()
        }
        runCatching { setForeground(foreground(0, items.size)) }
        var sent = 0
        for (item in items) {
            val ok = runCatching {
                val part = Uploads.filePart(applicationContext, PickedFile(item.uri, item.name, item.size, item.mime))
                apiCallNullable { deps.filesApi().upload(channelId, part, settings.path.toRequestBody("text/plain".toMediaType())) }
            }.onFailure { android.util.Log.w("CameraBackup", "Could not send ${item.name}: ${it.message}", it) }.isSuccess
            if (!ok) break
            sent++
            prefs.saveBackup { it.copy(since = item.addedMs) }
            runCatching { setForeground(foreground(sent, items.size)) }
        }
        prefs.saveBackup { if (sent > 0) it.copy(lastRun = System.currentTimeMillis(), lastCount = sent) else it.copy(lastRun = System.currentTimeMillis()) }
        if (sent > 0) {
            Notifications.finished(
                applicationContext, Notifications.BACKUP, NOTIFICATION_ID + 1,
                "Copia de la cámara", "$sent ${if (sent == 1) "elemento copiado" else "elementos copiados"} a ${settings.channelName ?: "el canal"}"
            )
        }
        return if (sent < items.size) Result.retry() else Result.success()
    }

    private fun newItems(s: BackupSettings): List<Item> {
        val out = mutableListOf<Item>()
        val collections = buildList {
            add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            if (s.videos) add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_ADDED
        )
        for (collection in collections) {
            applicationContext.contentResolver.query(
                collection, projection,
                "${MediaStore.MediaColumns.DATE_ADDED} > ?", arrayOf((s.since / 1000).toString()),
                "${MediaStore.MediaColumns.DATE_ADDED} ASC"
            )?.use { c ->
                val id = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val name = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val size = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val mime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val added = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                while (c.moveToNext()) {
                    val addedMs = c.getLong(added) * 1000
                    // DATE_ADDED has second resolution; skip what the last run already sent.
                    if (addedMs <= s.since) continue
                    out += Item(
                        ContentUris.withAppendedId(collection, c.getLong(id)),
                        c.getString(name) ?: "IMG_${c.getLong(id)}",
                        c.getLong(size),
                        c.getString(mime),
                        addedMs
                    )
                }
            }
        }
        return out.sortedBy { it.addedMs }.take(MAX_PER_RUN)
    }

    companion object {
        private val RUN_LOCK = kotlinx.coroutines.sync.Mutex()
        private const val WORK = "camera-backup"
        private const val NOTIFICATION_ID = 4210
        private const val MAX_PER_RUN = 200

        private fun constraints(s: BackupSettings) = Constraints.Builder()
            .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(s.chargingOnly)
            .build()

        /** Schedules (or cancels) the hourly backup to match the settings. */
        fun schedule(context: Context, s: BackupSettings) {
            val wm = WorkManager.getInstance(context)
            if (!s.enabled || s.channelId == null) {
                wm.cancelUniqueWork(WORK)
                return
            }
            val req = PeriodicWorkRequestBuilder<CameraBackupWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints(s))
                .build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun runNow(context: Context, s: BackupSettings) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "$WORK-now", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<CameraBackupWorker>().setConstraints(constraints(s)).build()
            )
        }
    }
}
