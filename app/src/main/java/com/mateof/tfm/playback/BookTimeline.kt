package com.mateof.tfm.playback

/**
 * The book timeline: every track one after the other, track `i` starting at
 * `starts[i]`. Positions, chapters and bookmarks of the server live on it;
 * the player only knows (track index, offset in the track).
 */
class BookTimeline(
    /** Where each track starts, ascending. */
    val starts: List<Long>,
    /** Length of each track; 0 when unknown. */
    val durations: List<Long>
) {
    init {
        require(starts.size == durations.size) { "starts and durations differ in size" }
    }

    val total: Long
        get() = if (starts.isEmpty()) 0 else starts.last() + durations.last()

    /** (track index, offset) of a global position; clamped to the book. */
    fun locate(globalMs: Long): Pair<Int, Long> {
        if (starts.isEmpty()) return 0 to 0L
        val g = globalMs.coerceAtLeast(0)
        var i = 0
        // Last track that starts at or before the position (ties go to the later, non-empty one).
        for (k in starts.indices) if (starts[k] <= g) i = k else break
        var offset = g - starts[i]
        val d = durations[i]
        if (d > 0 && offset > d) offset = d
        return i to offset
    }

    fun global(trackIndex: Int, offsetMs: Long): Long {
        if (starts.isEmpty()) return offsetMs.coerceAtLeast(0)
        val i = trackIndex.coerceIn(0, starts.lastIndex)
        return starts[i] + offsetMs.coerceAtLeast(0)
    }

    companion object {
        /** Builds the timeline from the server tracks; fills `startMs` when the server left it at 0. */
        fun of(tracks: List<Pair<Long, Long>>): BookTimeline {
            val starts = ArrayList<Long>(tracks.size)
            var running = 0L
            tracks.forEachIndexed { i, (start, duration) ->
                val s = if (i > 0 && start <= 0) running else start
                starts += s
                running = s + duration.coerceAtLeast(0)
            }
            return BookTimeline(starts, tracks.map { it.second.coerceAtLeast(0) })
        }
    }
}

/** A chapter as the pure logic sees it. */
data class ChapterSpan(val startMs: Long, val endMs: Long)

object BookChapters {

    /** Index of the chapter playing at [positionMs], or -1 before the first one / without chapters. */
    fun indexAt(chapters: List<ChapterSpan>, positionMs: Long): Int {
        var found = -1
        for (i in chapters.indices) {
            if (chapters[i].startMs <= positionMs) found = i else break
        }
        return found
    }

    /**
     * Where "previous chapter" goes: the start of the current chapter, or the one
     * before when the current one began less than [restartWindowMs] ago.
     */
    fun previousTarget(chapters: List<ChapterSpan>, positionMs: Long, restartWindowMs: Long = 3_000): Long {
        if (chapters.isEmpty()) return 0
        val i = indexAt(chapters, positionMs)
        if (i < 0) return 0
        val start = chapters[i].startMs
        return if (positionMs - start > restartWindowMs || i == 0) start else chapters[i - 1].startMs
    }

    /** Start of the next chapter, or null on the last one. */
    fun nextTarget(chapters: List<ChapterSpan>, positionMs: Long): Long? {
        val next = indexAt(chapters, positionMs) + 1
        return chapters.getOrNull(next)?.startMs
    }
}

object BookProgressRules {
    /** The server marks a book finished within its last 30 seconds. */
    const val FINISHED_WINDOW_MS = 30_000L

    /** Null when the length is unknown: let the server decide. */
    fun isFinished(positionMs: Long, durationMs: Long): Boolean? =
        if (durationMs <= 0) null else positionMs >= durationMs - FINISHED_WINDOW_MS

    /** 0-1, for progress bars. */
    fun fraction(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0) 0f else (positionMs.toDouble() / durationMs).toFloat().coerceIn(0f, 1f)
}
