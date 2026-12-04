package com.mateof.tfm.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.mateof.tfm.data.model.PlayerTrackDto
import com.mateof.tfm.data.repo.TrackKeys
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class QueueTrack(
    val url: String,
    val title: String,
    val artist: String? = null,
    val artworkUrl: String? = null,
    // Where the track lives on the server: a channel file or a local path.
    val channelId: String? = null,
    val fileId: String? = null,
    val localPath: String? = null,
    val channelName: String? = null,
    val fileName: String? = null,
    val sizeBytes: Long? = null,
    val mediaId: String = when {
        channelId != null && fileId != null -> TrackKeys.channel(channelId, fileId)
        localPath != null -> TrackKeys.local(localPath)
        else -> url
    },
    val album: String? = null,
    // A track of a cue sheet is a slice of its file: where it starts and ends, in ms.
    val clipStartMs: Long = 0,
    val clipEndMs: Long? = null
) {
    /** The key of the whole file, which is what an offline copy is saved under. */
    val fileKey: String
        get() = when {
            channelId != null && fileId != null -> TrackKeys.channel(channelId, fileId)
            localPath != null -> TrackKeys.local(localPath)
            else -> mediaId
        }

    val isClip: Boolean get() = clipStartMs > 0 || clipEndMs != null
}

data class NowPlaying(
    val title: String? = null,
    val artist: String? = null,
    val isPlaying: Boolean = false,
    val hasMedia: Boolean = false,
    val mediaId: String? = null,
    val artworkUri: Uri? = null,
    val artworkData: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean = other is NowPlaying &&
        title == other.title && artist == other.artist && isPlaying == other.isPlaying &&
        hasMedia == other.hasMedia && mediaId == other.mediaId && artworkUri == other.artworkUri &&
        (artworkData?.size ?: 0) == (other.artworkData?.size ?: 0)

    override fun hashCode(): Int = listOf(title, artist, isPlaying, hasMedia, mediaId, artworkUri).hashCode()
}

/** Keys of the [MediaMetadata.extras] that describe a track for the shared player data. */
object TrackExtras {
    const val CHANNEL_ID = "tfm.channelId"
    const val FILE_ID = "tfm.fileId"
    const val LOCAL_PATH = "tfm.localPath"
    const val CHANNEL_NAME = "tfm.channelName"
    const val FILE_NAME = "tfm.fileName"
    const val SIZE = "tfm.size"

    /** The server-side description of a queued item, null for anything that is not a server file. */
    fun toPlayerTrack(item: MediaItem, durationMs: Long? = null): PlayerTrackDto? {
        val key = item.mediaId
        if (!key.startsWith("channel:") && !key.startsWith("local:")) return null
        val md = item.mediaMetadata
        val extras = md.extras
        val channel = TrackKeys.parseChannel(key)
        val local = TrackKeys.parseLocal(key)
        val channelName = extras?.getString(CHANNEL_NAME)
        return PlayerTrackDto(
            key = key,
            channelId = channel?.first,
            fileId = channel?.second,
            isLocalFile = local != null,
            filePath = local,
            fileName = extras?.getString(FILE_NAME) ?: md.title?.toString(),
            channelName = channelName,
            title = md.title?.toString(),
            artist = md.artist?.toString()?.takeIf { it != channelName },
            album = md.albumTitle?.toString(),
            duration = durationMs?.takeIf { it > 0 }?.let { it / 1000.0 },
            fileSize = extras?.getLong(SIZE)?.takeIf { it > 0 }
        )
    }
}

/**
 * App-wide connection to [PlaybackService]'s media session. Keeps a small
 * [NowPlaying] state for the mini player and the sleep timer; screens that
 * need more detail talk to [controller] directly.
 */
@Singleton
class PlayerConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val offline: com.mateof.tfm.data.offline.OfflineStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = _controller.asStateFlow()

    private val _nowPlaying = MutableStateFlow(NowPlaying())
    val nowPlaying: StateFlow<NowPlaying> = _nowPlaying.asStateFlow()

    /** Wall-clock time (ms) when the sleep timer pauses playback, or null. */
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()
    private var sleepJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val md = player.mediaMetadata
            _nowPlaying.value = NowPlaying(
                title = md.title?.toString(),
                artist = md.artist?.toString(),
                isPlaying = player.isPlaying,
                hasMedia = player.mediaItemCount > 0,
                mediaId = player.currentMediaItem?.mediaId,
                artworkUri = md.artworkUri,
                artworkData = md.artworkData
            )
        }
    }

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching {
                val c = future.get()
                c.addListener(listener)
                _controller.value = c
            }
        }, MoreExecutors.directExecutor())
    }

    fun playQueue(tracks: List<QueueTrack>, startIndex: Int = 0) {
        val c = _controller.value ?: return
        val items = tracks.map { it.toMediaItem() }
        c.setMediaItems(items, startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), 0L)
        c.prepare()
        c.play()
    }

    /** Adds tracks right after the current one, or starts playing when nothing is queued. */
    fun playNext(tracks: List<QueueTrack>) {
        val c = _controller.value ?: return
        if (c.mediaItemCount == 0) return playQueue(tracks)
        c.addMediaItems(c.currentMediaItemIndex + 1, tracks.map { it.toMediaItem() })
    }

    fun enqueue(tracks: List<QueueTrack>) {
        val c = _controller.value ?: return
        if (c.mediaItemCount == 0) return playQueue(tracks)
        c.addMediaItems(tracks.map { it.toMediaItem() })
    }

    fun togglePlayPause() {
        val c = _controller.value ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { _controller.value?.seekToNextMediaItem() }

    fun previous() { _controller.value?.seekToPreviousMediaItem() }

    fun stopAndClear() {
        val c = _controller.value ?: return
        c.stop()
        c.clearMediaItems()
        cancelSleepTimer()
    }

    fun setSpeed(speed: Float) {
        _controller.value?.setPlaybackSpeed(speed)
    }

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        _sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            _controller.value?.pause()
            _sleepAt.value = null
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepAt.value = null
    }

    private fun QueueTrack.toMediaItem(): MediaItem = asMediaItem(offline)
}

/** The media item of a queue entry; a track saved on the phone plays from there, connection or not. */
fun QueueTrack.asMediaItem(offline: com.mateof.tfm.data.offline.OfflineStore? = null): MediaItem {
    val extras = Bundle().apply {
        channelId?.let { putString(TrackExtras.CHANNEL_ID, it) }
        fileId?.let { putString(TrackExtras.FILE_ID, it) }
        localPath?.let { putString(TrackExtras.LOCAL_PATH, it) }
        channelName?.let { putString(TrackExtras.CHANNEL_NAME, it) }
        putString(TrackExtras.FILE_NAME, fileName ?: title)
        sizeBytes?.let { putLong(TrackExtras.SIZE, it) }
    }
    val builder = MediaItem.Builder()
    if (isClip) {
        builder.setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clipStartMs)
                .setEndPositionMs(clipEndMs ?: C.TIME_END_OF_SOURCE)
                .build()
        )
    }
    return builder
        .setUri(offline?.localUri(mediaId) ?: offline?.localUri(fileKey) ?: url)
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artworkUrl?.let { Uri.parse(it) })
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setExtras(extras)
                .build()
        )
        .build()
}
