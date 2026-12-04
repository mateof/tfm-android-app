package com.mateof.tfm.data.offline

import android.content.Context
import com.mateof.tfm.data.prefs.ServerPreferences
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.TrackKeys
import com.mateof.tfm.playback.QueueTrack
import com.mateof.tfm.work.OfflineDownloadWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/** Queues tracks for offline listening, as MP3 when the user asked for it. */
@Singleton
class OfflineDownloads @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaUrls: MediaUrls,
    private val prefs: ServerPreferences,
    val store: OfflineStore
) {
    fun save(tracks: List<QueueTrack>): Int {
        val todo = tracks.filter { !store.has(it.mediaId) }
        OfflineDownloadWorker.enqueue(context, todo) { t -> if (prefs.offlineMp3.value) transcodedUrl(t) else null }
        return todo.size
    }

    private fun transcodedUrl(t: QueueTrack): String? {
        TrackKeys.parseChannel(t.mediaId)?.let { (ch, id) ->
            return mediaUrls.withKey("/api/v1/channels/$ch/files/$id/transcoded?format=mp3&bitrate=192")
        }
        TrackKeys.parseLocal(t.mediaId)?.let { path ->
            return mediaUrls.withKey("/api/v1/local/transcoded?path=" + URLEncoder.encode(path, "UTF-8") + "&format=mp3&bitrate=192")
        }
        return null
    }
}
