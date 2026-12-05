package com.mateof.tfm.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTimelineTest {

    // Three tracks: 0-10 min, 10-25 min, 25-30 min.
    private val min = 60_000L
    private val timeline = BookTimeline.of(listOf(0L to 10 * min, 10 * min to 15 * min, 25 * min to 5 * min))

    @Test
    fun global_position_maps_to_track_and_offset() {
        assertEquals(0 to 0L, timeline.locate(0))
        assertEquals(0 to 5 * min, timeline.locate(5 * min))
        assertEquals(1 to 0L, timeline.locate(10 * min))
        assertEquals(1 to 2 * min + 500, timeline.locate(12 * min + 500))
        assertEquals(2 to 4 * min, timeline.locate(29 * min))
    }

    @Test
    fun positions_outside_the_book_are_clamped() {
        assertEquals(0 to 0L, timeline.locate(-5_000))
        assertEquals(2 to 5 * min, timeline.locate(40 * min))
    }

    @Test
    fun track_and_offset_map_back_to_global() {
        assertEquals(0L, timeline.global(0, 0))
        assertEquals(12 * min, timeline.global(1, 2 * min))
        assertEquals(27 * min, timeline.global(2, 2 * min))
        listOf(0L, 7 * min, 10 * min, 19 * min + 123, 26 * min).forEach { g ->
            val (i, off) = timeline.locate(g)
            assertEquals(g, timeline.global(i, off))
        }
    }

    @Test
    fun total_is_where_the_last_track_ends() {
        assertEquals(30 * min, timeline.total)
    }

    @Test
    fun missing_track_starts_are_filled_from_the_durations() {
        val t = BookTimeline.of(listOf(0L to 1_000L, 0L to 2_000L, 0L to 3_000L))
        assertEquals(listOf(0L, 1_000L, 3_000L), t.starts)
        assertEquals(1 to 500L, t.locate(1_500))
    }

    @Test
    fun empty_book_does_not_crash() {
        val t = BookTimeline(emptyList(), emptyList())
        assertEquals(0 to 0L, t.locate(1234))
        assertEquals(0L, t.total)
    }

    private val chapters = listOf(
        ChapterSpan(0, 5 * min),
        ChapterSpan(5 * min, 12 * min),
        ChapterSpan(12 * min, 30 * min)
    )

    @Test
    fun current_chapter_lookup() {
        assertEquals(0, BookChapters.indexAt(chapters, 0))
        assertEquals(0, BookChapters.indexAt(chapters, 5 * min - 1))
        assertEquals(1, BookChapters.indexAt(chapters, 5 * min))
        assertEquals(2, BookChapters.indexAt(chapters, 29 * min))
        assertEquals(-1, BookChapters.indexAt(emptyList(), 10))
        assertEquals(-1, BookChapters.indexAt(listOf(ChapterSpan(1_000, 2_000)), 500))
    }

    @Test
    fun previous_chapter_restarts_the_current_one_unless_it_just_began() {
        assertEquals(5 * min, BookChapters.previousTarget(chapters, 8 * min))
        assertEquals(0L, BookChapters.previousTarget(chapters, 5 * min + 1_000))
        assertEquals(0L, BookChapters.previousTarget(chapters, 1_000))
        assertEquals(0L, BookChapters.previousTarget(emptyList(), 50_000))
    }

    @Test
    fun next_chapter_target() {
        assertEquals(5 * min, BookChapters.nextTarget(chapters, 0))
        assertEquals(12 * min, BookChapters.nextTarget(chapters, 6 * min))
        assertNull(BookChapters.nextTarget(chapters, 20 * min))
    }

    @Test
    fun finished_within_the_last_30_seconds() {
        val total = 30 * min
        assertEquals(false, BookProgressRules.isFinished(total - 31_000, total))
        assertEquals(true, BookProgressRules.isFinished(total - 30_000, total))
        assertEquals(true, BookProgressRules.isFinished(total, total))
        assertNull(BookProgressRules.isFinished(1_000, 0))
    }

    @Test
    fun progress_fraction_is_clamped() {
        assertEquals(0.5f, BookProgressRules.fraction(15 * min, 30 * min), 0.0001f)
        assertEquals(1f, BookProgressRules.fraction(40 * min, 30 * min), 0.0001f)
        assertEquals(0f, BookProgressRules.fraction(10, 0), 0.0001f)
    }

    @Test
    fun book_keys_round_trip() {
        assertEquals("abc:def", BookKeys.bookId(BookKeys.track("abc:def", 3)))
        assertNull(BookKeys.bookId("channel:1:2"))
        assertNull(BookKeys.bookId(null))
        assertTrue(BookKeys.track("x", 0).startsWith("book:"))
        assertFalse(BookKeys.track("x", 0).startsWith("channel:"))
    }
}
