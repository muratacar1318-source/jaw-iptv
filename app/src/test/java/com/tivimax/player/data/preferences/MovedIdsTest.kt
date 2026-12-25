package com.tivimax.player.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

class MovedIdsTest {
    private val moved = mapOf(1 to 10, 2 to 20)

    @Test
    fun `favoriler ve son izlenenler sirasi bozulmadan tasinir`() {
        assertEquals(listOf("10", "5", "20"), MovedIds.inTexts(listOf("1", "5", "2"), moved))
        assertEquals(listOf(20, 5, 10), MovedIds.inNumbers(listOf(2, 5, 1, 10), moved))
    }

    @Test
    fun `gruplarin adi ve kimligi korunur`() {
        val groups = listOf(LiveChannelGroup("g1", "Maçlar", listOf("2", "7")))
        assertEquals(listOf(LiveChannelGroup("g1", "Maçlar", listOf("20", "7"))), MovedIds.inGroups(groups, moved))
    }

    @Test
    fun `kaldigi yer yeni kimlige gecer ve cakismada en son izlenen kalir`() {
        val progress = mapOf(
            "1" to WatchProgress(1, 500L, 1000L, timestamp = 5L),
            "10" to WatchProgress(10, 100L, 1000L, timestamp = 2L),
            "7" to WatchProgress(7, 1L, 2L, timestamp = 1L)
        )
        assertEquals(
            mapOf("10" to WatchProgress(10, 500L, 1000L, timestamp = 5L), "7" to WatchProgress(7, 1L, 2L, timestamp = 1L)),
            MovedIds.inProgress(progress, moved)
        )
    }
}
