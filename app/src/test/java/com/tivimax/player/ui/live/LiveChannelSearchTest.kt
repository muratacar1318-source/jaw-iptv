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

    @Test
    fun `ada gore sirada turkce harfler alfabedeki yerinde durur`() {
        val sorted = listOf("Cem", "Çay", "Dem", "Işık", "İz", "Jet", "Son", "Şok", "Tek")
        val mixed = listOf("Şok", "Tek", "İz", "Çay", "Son", "Jet", "Dem", "Işık", "Cem")
            .mapIndexed { i, name -> LiveStream(streamId = i + 1, name = name) }
        assertEquals(sorted, LiveChannelSearch.search(mixed, "", SortOption.NAME_ASC).map { it.name })
        assertEquals(sorted.reversed(), LiveChannelSearch.search(mixed, "", SortOption.NAME_DESC).map { it.name })
    }
}
