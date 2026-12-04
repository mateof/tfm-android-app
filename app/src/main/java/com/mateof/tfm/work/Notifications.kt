package com.mateof.tfm.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.mateof.tfm.MainActivity
import com.mateof.tfm.R

/** Notification channels of the background work (uploads, offline downloads, camera backup). */
object Notifications {
    const val TRANSFERS = "transfers"
    const val BACKUP = "camera_backup"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(TRANSFERS, "Subidas y descargas", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(BACKUP, "Copia de la cámara", NotificationManager.IMPORTANCE_LOW))
    }

    fun progress(context: Context, channel: String, title: String, text: String?, done: Long, total: Long): android.app.Notification {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val max = if (total > 0) 1000 else 0
        val cur = if (total > 0) ((done.toDouble() / total) * 1000).toInt().coerceIn(0, 1000) else 0
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(open)
            .setProgress(max, cur, total <= 0)
            .build()
    }

    fun finished(context: Context, channel: String, id: Int, title: String, text: String?) {
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, n) }
    }
}
