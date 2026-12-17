package com.mateof.tfm.data.model

import com.mateof.tfm.core.ApiEnvelope
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Groups with topics as the server sends them, and as older servers do not. */
class TopicDtosTest {

    // Same settings as the app's Retrofit converter (AppModule).
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Test
    fun aChannelIsAGroupWithTopicsOnlyWhenTheServerSaysSo() {
        val forum = json.decodeFromString<ChannelDto>("""{"id":-1001,"name":"Pelis","isForum":true}""")
        assertTrue(forum.isForum)
        val plain = json.decodeFromString<ChannelDto>("""{"id":-1002,"name":"Música","isForum":false}""")
        assertFalse(plain.isForum)
        // Servers before `messages.topics` leave the field out.
        val older = json.decodeFromString<ChannelDto>("""{"id":-1003,"name":"Viejo","hasDatabase":true}""")
        assertFalse(older.isForum)
        assertTrue(older.hasDatabase)
    }

    @Test
    fun topicsAreReadFromTheEnvelopeInTheServerOrder() {
        val body = """
            {"success":true,"data":[
              {"id":7,"title":"Películas","color":"#ff93b2","lastMessageDate":"2026-12-01T10:00:00Z","isPinned":true,"isClosed":false},
              {"id":1,"title":"General","color":"#6fb9f0","lastMessageDate":"2026-12-02T10:00:00Z","isPinned":false,"isClosed":true,"extra":1}
            ]}
        """.trimIndent()
        val topics = json.decodeFromString<ApiEnvelope<List<ChatTopicDto>>>(body).data!!
        assertEquals(listOf(7, 1), topics.map { it.id })
        assertEquals("Películas", topics[0].title)
        assertEquals("#ff93b2", topics[0].color)
        assertTrue(topics[0].isPinned)
        assertFalse(topics[0].isClosed)
        assertTrue(topics[1].isClosed)
        assertEquals("2026-12-02T10:00:00Z", topics[1].lastMessageDate)
    }
}
