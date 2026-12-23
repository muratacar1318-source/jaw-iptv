package com.tivimax.player.data.repository

import com.tivimax.player.data.model.createXtreamGson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortEpgSupportTest {

    private val gson = createXtreamGson()

    @Test
    fun `bos dizi ve bos govde bos listedir`() {
        assertTrue(parseShortEpg(gson, "[]").isEmpty())
        assertTrue(parseShortEpg(gson, " [ ] ").isEmpty())
        assertTrue(parseShortEpg(gson, "").isEmpty())
        assertTrue(parseShortEpg(gson, "null").isEmpty())
        assertTrue(parseShortEpg(gson, """{"epg_listings":[]}""").isEmpty())
    }

    @Test
    fun `programlar okunur`() {
        val list = parseShortEpg(gson, """{"epg_listings":[{"id":"1","title":"SGFiZXI="}]}""")
        assertEquals(listOf("1"), list.map { it.id })
    }

    @Test
    fun `yalniz 429 ve 403 duraklatir`() {
        assertTrue(shouldPauseShortEpg(429))
        assertTrue(shouldPauseShortEpg(403))
        assertFalse(shouldPauseShortEpg(500))
        assertFalse(shouldPauseShortEpg(404))
    }
}
