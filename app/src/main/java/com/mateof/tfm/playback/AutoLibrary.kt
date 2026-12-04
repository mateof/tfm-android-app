package com.mateof.tfm.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.data.api.FilesApi
import com.mateof.tfm.data.api.PlaylistsApi
import com.mateof.tfm.data.offline.OfflineStore
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.PlayerDataRepository
import com.mateof.tfm.data.repo.TrackKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The browse tree that Android Auto (and other media browsers) shows:
 * favourites, recent, the music on the phone and the playlists. Items carry
 * the track key as media id; [resolve] turns ids back into playable items when
 * a car asks to play one.
 */
@Singleton
class AutoLibrary @Inject constructor(
    private val playerData: PlayerDataRepository,
    private val offline: OfflineStore,
    private val playlistsApi: PlaylistsApi,
    private val filesApi: FilesApi,
    private val mediaUrls: MediaUrls
) {
    private val known = ConcurrentHashMap<String, MediaItem>()

    fun root(): MediaItem = folder(ROOT, "TFM")

    private fun folder(id: String, title: String, icon: Uri? = null) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setArtworkUri(icon)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun remember(items: List<MediaItem>): List<MediaItem> {
        items.forEach { known[it.mediaId] = it }
        return items
    }

    suspend fun children(parentId: String): List<MediaItem> = withContext(Dispatchers.IO) {
        when {
            parentId == ROOT -> listOf(
                folder(FAVORITES, "Favoritas"),
                folder(RECENT, "Recientes"),
                folder(OFFLINE, "En el móvil"),
                folder(PLAYLISTS, "Listas")
            )
            parentId == FAVORITES -> remember(
                runCatching { playerData.favorites() }.getOrDefault(emptyList())
                    .mapNotNull { mediaUrls.playerTrack(it.toTrack())?.asMediaItem(offline) }
            )
            parentId == RECENT -> remember(
                runCatching { playerData.history(60) }.getOrDefault(emptyList())
                    .distinctBy { it.track.key }
                    .mapNotNull { mediaUrls.playerTrack(it.track)?.asMediaItem(offline) }
            )
            parentId == OFFLINE -> remember(
                offline.tracks.value.values.sortedByDescending { it.addedAt }.map { o ->
                    QueueTrack(
                        url = offline.localUri(o.key) ?: "",
                        title = o.title,
                        artist = o.artist ?: o.channelName,
                        channelId = o.channelId,
                        fileId = o.fileId,
                        localPath = TrackKeys.parseLocal(o.key),
                        channelName = o.channelName,
                        fileName = o.fileName,
                        mediaId = o.key
                    ).asMediaItem(offline)
                }
            )
            parentId == PLAYLISTS -> runCatching { apiCall { playlistsApi.list(sortBy = "name") } }.getOrDefault(emptyList())
                .map { folder("$PLAYLIST_PREFIX${it.id}", it.name) }
            parentId.startsWith(PLAYLIST_PREFIX) -> {
                val playlist = runCatching { apiCall { playlistsApi.get(parentId.removePrefix(PLAYLIST_PREFIX)) } }.getOrNull()
                    ?: return@withContext emptyList()
                val tracks = coroutineScope {
                    playlist.tracks.sortedBy { it.order }.map { t ->
                        async {
                            if (t.isLocalFile || !t.directUrl.isNullOrBlank()) {
                                val url = mediaUrls.withKey(t.directUrl) ?: return@async null
                                QueueTrack(url, (t.fileName ?: "Pista").substringBeforeLast('.'), t.channelName,
                                    localPath = if (t.isLocalFile) t.filePath else null, fileName = t.fileName)
                            } else {
                                val ch = t.channelId ?: return@async null
                                val id = t.fileId ?: return@async null
                                runCatching { apiCall { filesApi.get(ch, id) } }.getOrNull()
                                    ?.let { mediaUrls.channelTrack(it, ch, t.channelName) }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                remember(tracks.map { it.asMediaItem(offline) })
            }
            else -> emptyList()
        }
    }

    /** Playable items for ids sent by a browser; items from the app already carry their URI. */
    suspend fun resolve(items: List<MediaItem>): List<MediaItem> = items.mapNotNull { item ->
        if (item.localConfiguration != null) return@mapNotNull item
        known[item.mediaId]?.let { return@mapNotNull it }
        offline.localUri(item.mediaId)?.let { uri ->
            val o = offline.tracks.value[item.mediaId]
            return@mapNotNull QueueTrack(uri, o?.title ?: "Pista", o?.artist, mediaId = item.mediaId).asMediaItem(offline)
        }
        TrackKeys.parseChannel(item.mediaId)?.let { (ch, id) ->
            runCatching { apiCall { filesApi.get(ch, id) } }.getOrNull()?.let { mediaUrls.channelTrack(it, ch, null)?.asMediaItem(offline) }
        }
    }

    companion object {
        const val ROOT = "root"
        const val FAVORITES = "favorites"
        const val RECENT = "recent"
        const val OFFLINE = "offline"
        const val PLAYLISTS = "playlists"
        const val PLAYLIST_PREFIX = "playlist:"
    }
}
