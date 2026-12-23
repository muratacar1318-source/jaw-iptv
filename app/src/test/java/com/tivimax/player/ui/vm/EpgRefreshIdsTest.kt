package com.tivimax.player.ui.vm

import org.junit.Assert.assertEquals
import org.junit.Test

class EpgRefreshIdsTest {
    @Test
    fun `once dolu kanallar sonra bos isaretliler eskiden yeniye okunur`() {
        val ids = refreshIds(linkedSetOf(7, 3), mapOf(10 to 300L, 11 to 100L, 12 to 200L))
        assertEquals(listOf(7, 3, 11, 12, 10), ids)
    }

    @Test
    fun `bos isaretlilerden yalniz en son yuz tanesi okunur`() {
        val empty = (1..150).associateWith { it.toLong() }
        assertEquals(listOf(500) + (51..150).toList(), refreshIds(setOf(500), empty))
    }

    @Test
    fun `iki kumede de olan kanal bir kez okunur`() {
        assertEquals(listOf(1, 2, 3), refreshIds(linkedSetOf(1, 2), mapOf(2 to 10L, 3 to 20L)))
    }

    @Test
    fun `hic kanal yoksa liste bostur`() {
        assertEquals(emptyList<Int>(), refreshIds(emptySet(), emptyMap()))
    }
}
