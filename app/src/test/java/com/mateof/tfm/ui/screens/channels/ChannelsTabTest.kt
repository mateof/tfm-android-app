package com.mateof.tfm.ui.screens.channels

import com.mateof.tfm.data.model.ChannelDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelsTabTest {

    private val channels = listOf(
        ChannelDto(id = 1, name = "Pelis", type = "channel", isOwner = true),
        ChannelDto(id = 2, name = "Amigos", type = "group"),
        ChannelDto(id = 3, name = "Foro", type = "group", isForum = true, isOwner = true),
        ChannelDto(id = 4, name = "Bot", type = "chat"),
        ChannelDto(id = 5, name = "Sin tipo", type = null)
    )

    @Test
    fun groupsAreEveryGroupWithTopicsOrNot() {
        assertEquals(listOf(2L, 3L), ChannelsTab.GROUPS.keep(channels).map { it.id })
    }

    @Test
    fun mineIsWhatTheUserOwnsAndTheRestKeepsEverything() {
        assertEquals(listOf(1L, 3L), ChannelsTab.MINE.keep(channels).map { it.id })
        assertEquals(channels, ChannelsTab.ALL.keep(channels))
        assertEquals(channels, ChannelsTab.FAVORITES.keep(channels))
    }

    @Test
    fun onlyTheTabsTheServerCannotFilterReadTheWholeList() {
        assertTrue(ChannelsTab.GROUPS.filtersLocally)
        assertTrue(ChannelsTab.MINE.filtersLocally)
        assertFalse(ChannelsTab.ALL.filtersLocally)
        assertFalse(ChannelsTab.FAVORITES.filtersLocally)
    }
}
