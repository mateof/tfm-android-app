package com.mateof.tfm.ui.screens.library

import com.mateof.tfm.data.model.LibraryItemDto
import com.mateof.tfm.data.model.LibraryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Documentales chip next to Películas and Series. */
class LibraryDocumentariesTest {

    private val movie = LibraryItemDto(id = "m", kind = LibraryKind.MOVIE, title = "Alien")
    private val show = LibraryItemDto(id = "s", kind = LibraryKind.SERIES, title = "Lost")
    private val doc = LibraryItemDto(id = "d", kind = LibraryKind.MOVIE, title = "Planeta azul", isDocumentary = true)

    private val state = LibraryUiState(
        loading = false,
        movies = listOf(movie),
        series = listOf(show),
        documentaries = listOf(doc),
        hasDocumentaries = true
    )

    @Test
    fun eachChipShowsItsOwnTitles() {
        assertEquals(listOf(movie), state.copy(kind = LibraryKind.MOVIE).visible)
        assertEquals(listOf(show), state.copy(kind = LibraryKind.SERIES).visible)
        assertEquals(listOf(doc), state.copy(kind = LibraryKind.DOCUMENTARY).visible)
        assertTrue(state.copy(kind = LISTS).visible.isEmpty())
        assertTrue(state.copy(kind = SAGAS).visible.isEmpty())
    }

    @Test
    fun theSearchFiltersDocumentariesToo() {
        val docs = state.copy(kind = LibraryKind.DOCUMENTARY)
        assertEquals(listOf(doc), docs.copy(search = "planeta").visible)
        assertTrue(docs.copy(search = "alien").visible.isEmpty())
    }

    @Test
    fun theSubtitleCountsDocumentariesOnlyWhenTheServerHasThem() {
        assertEquals("1 películas · 1 series · 1 documentales", state.summary)
        val older = LibraryUiState(movies = listOf(movie), series = listOf(show))
        assertEquals("1 películas · 1 series", older.summary)
        assertNull(LibraryUiState().summary)
    }

    @Test
    fun anEmptyMoviesChipOpensOnTheFirstKindWithTitles() {
        assertEquals(LibraryKind.MOVIE, firstKindWithItems(LibraryKind.MOVIE, listOf(movie), listOf(show), listOf(doc)))
        assertEquals(LibraryKind.SERIES, firstKindWithItems(LibraryKind.MOVIE, emptyList(), listOf(show), listOf(doc)))
        assertEquals(LibraryKind.DOCUMENTARY, firstKindWithItems(LibraryKind.MOVIE, emptyList(), emptyList(), listOf(doc)))
        assertEquals(LibraryKind.MOVIE, firstKindWithItems(LibraryKind.MOVIE, emptyList(), emptyList(), emptyList()))
        // A chip the user picked stays picked.
        assertEquals(SAGAS, firstKindWithItems(SAGAS, emptyList(), listOf(show), listOf(doc)))
    }
}
