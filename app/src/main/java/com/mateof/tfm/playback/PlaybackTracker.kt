package com.mateof.tfm.playback

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.api.FilesApi
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.model.PreloadRequest
import com.mateof.tfm.data.repo.PlayerDataRepository
import com.mateof.tfm.data.repo.ServerCapabilities
import com.mateof.tfm.data.repo.TrackKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lives next to the service's player and reports what is played to the
 * server: a history entry after 30 seconds (like the web player), resume
 * points for long audio, and a preload of the next track into the server
 * cache. Everything here is fire-and-forget.
 */
@Singleton
class PlaybackTracker @Inject constructor(
    private val playerData: PlayerDataRepository,
    private val capabilities: ServerCapabilities,
    private val filesApi: FilesApi
) {
    private var scope: CoroutineScope? = null
    private var player: Player? = null
    private var ticker: Job? = null

    private var currentKey: String? = null
    private var listenedMs = 0L
    private var recorded = false
    private var resumeChecked = false
    private var lastTickAt = 0L

    /** One-line messages for the UI ("Continuando desde 12:30"). */
    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    private var appContext: android.content.Context? = null

    /** Keeps the home screen widget in step with the player. */
    private fun publishWidget() {
        val p = player
        val md = p?.mediaMetadata
        com.mateof.tfm.widget.NowPlayingState.title = if (p != null && p.mediaItemCount > 0) md?.title?.toString() else null
        com.mateof.tfm.widget.NowPlayingState.artist = md?.artist?.toString()
        com.mateof.tfm.widget.NowPlayingState.playing = p?.isPlaying == true
        val ctx = appContext ?: return
        scope?.launch { com.mateof.tfm.widget.NowPlayingWidget.refresh(ctx) }
    }

    fun togglePlayPause() {
        scope?.launch { player?.let { if (it.isPlaying) it.pause() else it.play() } }
    }

    fun next() {
        scope?.launch { player?.seekToNextMediaItem() }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_TIMELINE_CHANGED)) {
                publishWidget()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            finishCurrent(completed = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            startTrack(mediaItem)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) startTicker() else {
                tick()
                stopTicker()
                saveResume()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> maybeResume()
                Player.STATE_ENDED -> finishCurrent(completed = true)
            }
        }
    }

    fun attach(player: Player, context: android.content.Context) {
        detach()
        instance = this
        appContext = context.applicationContext
        this.player = player
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        player.addListener(listener)
        startTrack(player.currentMediaItem)
    }

    fun detach() {
        player?.removeListener(listener)
        player = null
        publishWidget()
        stopTicker()
        scope?.cancel()
        scope = null
    }

    private fun startTrack(item: MediaItem?) {
        currentKey = item?.mediaId?.takeIf { it.startsWith("channel:") || it.startsWith("local:") }
        listenedMs = 0
        recorded = false
        resumeChecked = false
        lastTickAt = System.currentTimeMillis()
        preloadNext()
        if (player?.playbackState == Player.STATE_READY) maybeResume()
    }

    private fun startTicker() {
        lastTickAt = System.currentTimeMillis()
        if (ticker?.isActive == true) return
        ticker = scope?.launch {
            var n = 0
            while (isActive) {
                delay(TICK_MS)
                tick()
                if (++n % RESUME_EVERY_TICKS == 0) saveResume()
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private fun tick() {
        val now = System.currentTimeMillis()
        if (player?.isPlaying == true) listenedMs += (now - lastTickAt).coerceIn(0, 2 * TICK_MS)
        lastTickAt = now
        if (!recorded && listenedMs >= PLAY_COUNTS_AFTER_MS) record(completed = false)
    }

    private fun record(completed: Boolean) {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        if (currentKey == null || recorded) return
        recorded = true
        val track = TrackExtras.toPlayerTrack(item, p.duration.takeIf { it != C.TIME_UNSET }) ?: return
        playerData.recordPlay(track, p.currentPosition / 1000.0, completed)
    }

    private fun finishCurrent(completed: Boolean) {
        // A track that ended counts as played even if it was short.
        if (completed && !recorded && currentKey != null && listenedMs > 0) record(completed = true)
    }

    private fun isLong(p: Player): Boolean {
        val d = p.duration
        return d != C.TIME_UNSET && d >= LONG_TRACK_MS
    }

    private fun saveResume() {
        val p = player ?: return
        if (currentKey == null || !isLong(p)) return
        val item = p.currentMediaItem ?: return
        val position = p.currentPosition
        if (position < MIN_RESUME_MS) return
        val track = TrackExtras.toPlayerTrack(item, p.duration) ?: return
        playerData.saveResume(track, position / 1000.0, p.duration / 1000.0)
    }

    /** Long audio starts where it was left, on this device or any other. */
    private fun maybeResume() {
        val p = player ?: return
        val key = currentKey ?: return
        if (resumeChecked || !isLong(p)) return
        resumeChecked = true
        if (p.currentPosition > MIN_RESUME_MS) return
        scope?.launch {
            val seconds = playerData.resumePosition(key) ?: return@launch
            val target = (seconds * 1000).toLong()
            // The user may have moved on, or seeked, while we asked.
            if (player?.currentMediaItem?.mediaId != key || (player?.currentPosition ?: 0) > MIN_RESUME_MS) return@launch
            player?.seekTo(target)
            _notices.tryEmit("Continuando desde ${Format.duration(target)}")
        }
    }

    private fun preloadNext() {
        val p = player ?: return
        if (!capabilities.has(Feature.PRELOAD)) return
        val nextIndex = p.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val next = p.getMediaItemAt(nextIndex)
        val (channelId, fileId) = TrackKeys.parseChannel(next.mediaId) ?: return
        scope?.launch {
            withContext(Dispatchers.IO) {
                runCatching { filesApi.preload(channelId, PreloadRequest(listOf(fileId))) }
                    .onFailure { Log.w(TAG, "preload: ${it.message}") }
            }
        }
    }

    companion object {
        /** The tracker of the running service, for the widget's buttons. */
        @Volatile var instance: PlaybackTracker? = null
        private const val TAG = "PlaybackTracker"
        private const val TICK_MS = 1_000L
        private const val RESUME_EVERY_TICKS = 15
        private const val PLAY_COUNTS_AFTER_MS = 30_000L
        private const val LONG_TRACK_MS = 20 * 60_000L
        private const val MIN_RESUME_MS = 10_000L
    }
}
