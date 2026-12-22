package com.tivimax.player.ui.live

import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SortOption
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveChannelSearchTest {
    private val channels = listOf(
        LiveStream(streamId = 1, name = "Işık TV", added = "100"),
        LiveStream(streamId = 2, name = "Spor", added = "300"),
        LiveStream(streamId = 3, name = "ŞOK TV", added = "200"),
        LiveStream(streamId = 4, name = "a TV", added = null)
    )

    private fun ids(query: String, sort: SortOption = SortOption.DEFAULT) =
        LiveChannelSearch.search(channels, query, sort).map { it.streamId }

    @Test
    fun `turkce harf ve buyukluk farki aramayi bozmaz`() {
        assertEquals(listOf(1), ids("IŞIK"))
        assertEquals(listOf(3), ids("şok"))
    }

    @Test
    fun `varsayilan sirada liste sirasi korunur`() = assertEquals(listOf(1, 3, 4), ids("tv"))

    @Test
    fun `secili siralama sonuclara uygulanir`() {
        assertEquals(listOf(4, 1, 3), ids("tv", SortOption.NAME_ASC))
        assertEquals(listOf(3, 1, 4), ids("tv", SortOption.NAME_DESC))
        assertEquals(listOf(3, 1, 4), ids("tv", SortOption.ADDED_DESC))
    }
}
