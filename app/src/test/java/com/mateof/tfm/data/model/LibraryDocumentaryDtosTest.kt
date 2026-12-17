package com.mateof.tfm.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Documentaries as the server sends them (`library.documentaries`), and as older servers do not. */
class LibraryDocumentaryDtosTest {

    // Same settings as the app's Retrofit converter (AppModule).
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Test
    fun aDocumentaryKeepsItsMovieOrSeriesKind() {
        val movie = json.decodeFromString<LibraryItemDto>("""{"id":"a","kind":"movie","title":"Planeta","isDocumentary":true}""")
        assertEquals(LibraryKind.MOVIE, movie.kind)
        assertTrue(movie.isDocumentary)
        val series = json.decodeFromString<LibraryItemDto>("""{"id":"b","kind":"series","title":"Cosmos","isDocumentary":true,"seasonCount":2}""")
        assertEquals(LibraryKind.SERIES, series.kind)
        assertTrue(series.isDocumentary)
    }

    @Test
    fun olderServersLeaveIsDocumentaryOut() {
        val item = json.decodeFromString<LibraryItemDto>("""{"id":"a","kind":"movie","title":"Alien"}""")
        assertFalse(item.isDocumentary)
        val detail = json.decodeFromString<LibraryItemDetailDto>("""{"id":"a","kind":"series","title":"Lost"}""")
        assertFalse(detail.isDocumentary)
        val documentary = json.decodeFromString<LibraryItemDetailDto>("""{"id":"c","kind":"movie","title":"Océanos","isDocumentary":true}""")
        assertTrue(documentary.isDocumentary)
    }

    @Test
    fun statsCountDocumentariesOnlyWhenTheServerDoes() {
        val stats = json.decodeFromString<LibraryStatsDto>("""{"enabled":true,"movies":10,"series":3,"documentaries":4}""")
        assertEquals(10, stats.movies)
        assertEquals(3, stats.series)
        assertEquals(4, stats.documentaries)
        val older = json.decodeFromString<LibraryStatsDto>("""{"enabled":true,"movies":14,"series":3}""")
        assertNull(older.documentaries)
    }

    @Test
    fun theSectionAndTheCapabilityHaveTheServerNames() {
        assertEquals("documentary", LibraryKind.DOCUMENTARY)
        assertEquals("library.documentaries", Feature.LIBRARY_DOCUMENTARIES)
    }
}
