package com.mateof.tfm.ui.screens.chat

import com.mateof.tfm.data.model.ChatTopicDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class TopicLabelsTest {

    @Test
    fun generalIsAHashAndTheRestTheirFirstLetter() {
        assertEquals("#", TopicLabels.initial(ChatTopicDto(id = 1, title = "General")))
        assertEquals("P", TopicLabels.initial(ChatTopicDto(id = 7, title = "  películas")))
        assertEquals("É", TopicLabels.initial(ChatTopicDto(id = 8, title = "éxitos")))
        // An emoji is kept whole, not split in half.
        assertEquals("🎬", TopicLabels.initial(ChatTopicDto(id = 9, title = "🎬 Cine")))
        assertEquals("?", TopicLabels.initial(ChatTopicDto(id = 10, title = " ")))
    }

    @Test
    fun colorsAreOpaqueAndOnlyFromHexTriplets() {
        assertEquals(0xFFFF93B2L, TopicLabels.color("#ff93b2"))
        assertEquals(0xFF6FB9F0L, TopicLabels.color("6FB9F0"))
        assertNull(TopicLabels.color(null))
        assertNull(TopicLabels.color("#fff"))
        assertNull(TopicLabels.color("#zzzzzz"))
    }

    @Test
    fun theLastMessageIsSaidRelativeToNow() {
        val now = Instant.parse("2026-12-17T18:00:00Z")
        fun ago(iso: String?) = TopicLabels.ago(iso, now, ZoneOffset.UTC)
        assertEquals("ahora", ago("2026-12-17T17:59:30Z"))
        assertEquals("hace 5 min", ago("2026-12-17T17:55:00Z"))
        assertEquals("hace 3 h", ago("2026-12-17T15:00:00Z"))
        // Offsets and fractions, or no offset at all (UTC).
        assertEquals("hace 3 h", ago("2026-12-17T15:59:59.5+01:00"))
        assertEquals("hace 3 h", ago("2026-12-17T15:00:00"))
        assertEquals("ayer", ago("2026-12-16T23:00:00Z"))
        assertEquals("hace 4 días", ago("2026-12-13T09:00:00Z"))
        assertEquals("1 de marzo", ago("2026-03-01T09:00:00Z"))
        assertEquals("1 de marzo de 2025", ago("2025-03-01T09:00:00Z"))
        assertEquals("", ago(null))
        assertEquals("", ago("no es una fecha"))
    }
}
