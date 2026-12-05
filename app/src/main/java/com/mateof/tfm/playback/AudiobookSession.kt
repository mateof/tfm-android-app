package com.mateof.tfm.playback

import android.util.Log
import androidx.media3.common.Player
import com.mateof.tfm.core.ApiException
import com.mateof.tfm.data.model.AudiobookBookmarkDto
import com.mateof.tfm.data.model.AudiobookDetailDto
import com.mateof.tfm.data.model.AudiobookProgressRequest
import com.mateof.tfm.data.repo.AudiobookRepository
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.PendingBookProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class BookPlaybackState(
    val book: AudiobookDetailDto? = null,
    /** On the book timeline. */
    val positionMs: Long = 0,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val chapterIndex: Int = -1,
    val speed: Float = 1f,
    val sleepAtChapterEnd: Boolean = false
) {
    val chapterTitle: String?
        get() = book?.chapters?.getOrNull(chapterIndex)?.title?.takeIf { it.isNotBlank() }
}

/** Media ids of book tracks: `book:<bookId>:<trackIndex>`. */
object BookKeys {
    fun track(bookId: String, index: Int) = "book:$bookId:$index"
    fun bookId(mediaId: String?): String? =
        mediaId?.takeIf { it.startsWith("book:") }?.removePrefix("book:")?.substringBeforeLast(':')
}

/**
 * Plays an audiobook on the app's media session: the tracks are a playlist
 * and this class maps the player's (track, offset) to the book timeline. It
 * watches the service's player (like [PlaybackTracker]) and keeps the
 * server's progress up to date: every [SYNC_EVERY_MS] while playing, on
 * pause, on chapter change and when the book stops. A position the server
 * did not get stays in [PendingBookProgress] and goes with the next sync.
 */
@Singleton
class AudiobookSession @Inject constructor(
    private val connection: PlayerConnection,
    private val repo: AudiobookRepository,
    private val pending: PendingBookProgress,
    private val urls: MediaUrls
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow(BookPlaybackState())
    val state: StateFlow<BookPlaybackState> = _state.asStateFlow()

    private var attached: Player? = null
    private var timeline = BookTimeline(emptyList(), emptyList())
    private var chapters: List<ChapterSpan> = emptyList()
    private var ticker: Job? = null
    // Between start() and the player showing the book's first item.
    private var starting = false
    private var lastPositionMs = 0L
    private var lastSyncAt = 0L
    private var sleepTargetMs: Long? = null
    private val flushLock = Mutex()

    private val book: AudiobookDetailDto? get() = _state.value.book

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = onPlayerEvents(player, events)
    }

    fun attach(player: Player) {
        attached?.removeListener(listener)
        attached = player
        player.addListener(listener)
        scope.launch { flush() }
    }

    fun detach() {
        if (book != null) syncNow()
        attached?.removeListener(listener)
        attached = null
        stopTicker()
    }

    private suspend fun player(): Player? =
        attached ?: withTimeoutOrNull(5_000) { connection.controller.filterNotNull().first() }

    /** Where to start: an unsent local position if it is newer than the server's, else the server's. */
    fun resumePosition(book: AudiobookDetailDto): Long {
        val server = book.progress
        val local = pending.get(book.id)
        val serverAt = server?.lastPlayedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L
        if (local != null && local.at >= serverAt && local.finished != true) return local.positionMs
        if (server == null || server.finished) return 0
        return server.positionMs.coerceAtLeast(0)
    }

    /** Starts [book] at [startMs] on its timeline. False when the player is not available. */
    suspend fun start(book: AudiobookDetailDto, startMs: Long, speed: Float? = null): Boolean {
        if (book.tracks.isEmpty()) return false
        val p = player() ?: return false
        val current = this.book
        if (current != null && current.id != book.id) syncNow()

        timeline = BookTimeline.of(book.tracks.map { it.startMs to it.durationMs })
        chapters = book.chapters.map { ChapterSpan(it.startMs, it.endMs) }
        val (index, offset) = timeline.locate(startMs)
        val rate = (speed ?: book.progress?.speed?.toFloat() ?: _state.value.speed.takeIf { current?.id == book.id } ?: 1f)
            .coerceIn(MIN_SPEED, MAX_SPEED)
        starting = true
        lastPositionMs = startMs
        lastSyncAt = System.currentTimeMillis()
        sleepTargetMs = null
        // The position is being replaced: an older unsent one must not win later.
        pending.remove(book.id)
        _state.value = BookPlaybackState(
            book = book,
            positionMs = startMs,
            chapterIndex = BookChapters.indexAt(chapters, startMs),
            speed = rate
        )

        val items = book.tracks.mapIndexed { i, t ->
            QueueTrack(
                url = urls.withKey(t.playbackUrl.ifBlank { t.contentUrl }) ?: t.playbackUrl,
                title = book.title,
                artist = book.authors.joinToString(", ").ifBlank { null },
                album = t.title?.takeIf { it.isNotBlank() } ?: book.title,
                artworkUrl = urls.absolute(book.coverUrl),
                fileName = t.fileName,
                sizeBytes = t.size,
                mediaId = BookKeys.track(book.id, i)
            ).asMediaItem()
        }
        p.setMediaItems(items, index, offset)
        p.setPlaybackSpeed(rate)
        p.prepare()
        p.play()
        return true
    }

    fun isCurrent(bookId: String): Boolean = book?.id == bookId

    fun togglePlayPause() {
        val p = attached ?: connection.controller.value ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun seekTo(globalMs: Long) {
        val p = attached ?: connection.controller.value ?: return
        val total = timeline.total.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = globalMs.coerceIn(0, total)
        val (i, off) = timeline.locate(target)
        p.seekTo(i, off)
        updatePosition(target)
        if (!p.isPlaying) syncNow(positionMs = target)
    }

    fun skip(deltaMs: Long) = seekTo(currentPosition() + deltaMs)

    fun previousChapter() {
        if (chapters.isEmpty()) return seekTo(0)
        seekTo(BookChapters.previousTarget(chapters, currentPosition()))
    }

    fun nextChapter() {
        BookChapters.nextTarget(chapters, currentPosition())?.let(::seekTo)
    }

    fun setSpeed(speed: Float) {
        val s = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        (attached ?: connection.controller.value)?.setPlaybackSpeed(s)
        _state.update { it.copy(speed = s) }
    }

    fun setSleepMinutes(minutes: Int) {
        sleepTargetMs = null
        _state.update { it.copy(sleepAtChapterEnd = false) }
        connection.setSleepTimer(minutes)
    }

    /** Pauses when the current chapter ends (or the current track, for books without chapters). */
    fun sleepAtChapterEnd() {
        connection.cancelSleepTimer()
        val pos = currentPosition()
        val i = BookChapters.indexAt(chapters, pos)
        sleepTargetMs = if (i >= 0) chapters[i].endMs.takeIf { it > pos } ?: BookChapters.nextTarget(chapters, pos)
        else {
            val (track, _) = timeline.locate(pos)
            timeline.durations[track].takeIf { it > 0 }?.let { timeline.starts[track] + it }
        }
        _state.update { it.copy(sleepAtChapterEnd = sleepTargetMs != null) }
    }

    fun cancelSleep() {
        sleepTargetMs = null
        _state.update { it.copy(sleepAtChapterEnd = false) }
        connection.cancelSleepTimer()
    }

    suspend fun addBookmark(note: String?): AudiobookBookmarkDto? {
        val b = book ?: return null
        val created = repo.addBookmark(b.id, currentPosition(), note)
        replaceBookmarks(b.id) { it + created }
        return created
    }

    /** Keeps the playing copy of a book in step with changes made elsewhere (detail screen). */
    fun replaceBookmarks(bookId: String, change: (List<AudiobookBookmarkDto>) -> List<AudiobookBookmarkDto>) {
        _state.update { s ->
            s.book?.takeIf { it.id == bookId }
                ?.let { b -> s.copy(book = b.copy(bookmarks = change(b.bookmarks).sortedBy { it.positionMs })) } ?: s
        }
    }

    fun currentPosition(): Long {
        val p = attached ?: connection.controller.value ?: return lastPositionMs
        val b = book ?: return lastPositionMs
        if (BookKeys.bookId(p.currentMediaItem?.mediaId) != b.id) return lastPositionMs
        return timeline.global(p.currentMediaItemIndex, p.currentPosition)
    }

    // ---------------------------------------------------------------------

    private fun onPlayerEvents(player: Player, events: Player.Events) {
        val b = book ?: return
        val currentBook = BookKeys.bookId(player.currentMediaItem?.mediaId)
        if (currentBook == b.id) {
            starting = false
        } else if (!starting) {
            endSession()
            return
        }
        if (starting) return

        val pos = currentPosition()
        updatePosition(pos)
        _state.update {
            it.copy(
                isPlaying = player.isPlaying,
                buffering = player.playbackState == Player.STATE_BUFFERING,
                speed = player.playbackParameters.speed
            )
        }
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
            if (player.isPlaying) startTicker() else {
                stopTicker()
                if (player.playbackState != Player.STATE_ENDED) syncNow()
            }
        }
        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_ENDED &&
            !player.hasNextMediaItem()
        ) {
            val total = b.totalMs
            syncNow(positionMs = total.takeIf { it > 0 } ?: pos, finished = true)
        }
    }

    private fun updatePosition(pos: Long) {
        lastPositionMs = pos
        val chapter = BookChapters.indexAt(chapters, pos)
        val previous = _state.value.chapterIndex
        _state.update { it.copy(positionMs = pos, chapterIndex = chapter) }
        if (chapter != previous && previous >= 0) syncNow(positionMs = pos)
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (book == null || starting) continue
                val pos = currentPosition()
                updatePosition(pos)
                sleepTargetMs?.let { target ->
                    if (pos >= target - 250) {
                        sleepTargetMs = null
                        _state.update { it.copy(sleepAtChapterEnd = false) }
                        (attached ?: connection.controller.value)?.pause()
                    }
                }
                if (System.currentTimeMillis() - lastSyncAt >= SYNC_EVERY_MS) syncNow()
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    /** The player moved on to something else (or was cleared): last sync and forget the book. */
    private fun endSession() {
        syncNow(positionMs = lastPositionMs)
        stopTicker()
        sleepTargetMs = null
        val speed = _state.value.speed
        _state.value = BookPlaybackState()
        timeline = BookTimeline(emptyList(), emptyList())
        chapters = emptyList()
        // Books are often listened to faster; music should not inherit it.
        if (speed != 1f) (attached ?: connection.controller.value)?.setPlaybackSpeed(1f)
    }

    private fun syncNow(positionMs: Long? = null, finished: Boolean? = null) {
        val b = book ?: return
        if (starting) return
        val pos = positionMs ?: currentPosition()
        val total = b.totalMs
        val entry = PendingBookProgress.Entry(
            positionMs = pos,
            durationMs = total.takeIf { it > 0 },
            speed = _state.value.speed.toDouble(),
            finished = finished ?: BookProgressRules.isFinished(pos, total),
            at = System.currentTimeMillis()
        )
        pending.put(b.id, entry)
        lastSyncAt = entry.at
        scope.launch { flush() }
    }

    /** Sends every unsent position; stops at the first network failure and tries again on the next sync. */
    private suspend fun flush() = flushLock.withLock {
        for ((id, e) in pending.all()) {
            val result = runCatching {
                repo.saveProgress(id, AudiobookProgressRequest(e.positionMs, e.durationMs, e.finished, e.speed))
            }
            val error = result.exceptionOrNull()
            when {
                error == null -> {
                    pending.remove(id, e)
                    val progress = result.getOrNull()
                    if (progress != null) _state.update { s ->
                        s.book?.takeIf { it.id == id }?.let { b -> s.copy(book = b.copy(progress = progress)) } ?: s
                    }
                }
                // The book is gone from the server: nothing to retry.
                error is ApiException && error.httpStatus == 404 -> pending.remove(id, e)
                else -> {
                    Log.w(TAG, "progress of $id not saved: ${error.message}")
                    break
                }
            }
        }
    }

    companion object {
        private const val TAG = "AudiobookSession"
        private const val TICK_MS = 500L
        const val SYNC_EVERY_MS = 15_000L
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 3f
    }
}
