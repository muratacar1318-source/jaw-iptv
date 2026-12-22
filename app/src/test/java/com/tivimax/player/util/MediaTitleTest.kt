package com.tivimax.player.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTitleTest {
    @Test
    fun `sondaki parantezli yil addan ayrilir`() {
        assertEquals(MediaTitle("Baskı", "2026"), splitMediaTitle("Baskı (2026)"))
        assertEquals(MediaTitle("Grizzly Night", "2025"), splitMediaTitle("Grizzly Night [2025] "))
        assertEquals(MediaTitle("Kong", "1933"), splitMediaTitle("Kong(1933)"))
    }

    @Test
    fun `ada ait sayilara dokunulmaz`() {
        assertEquals(MediaTitle("Blade Runner 2049", null), splitMediaTitle("Blade Runner 2049"))
        assertEquals(MediaTitle("1917", null), splitMediaTitle("1917"))
        assertEquals(MediaTitle("Blade Runner 2049", "2017"), splitMediaTitle("Blade Runner 2049 (2017)"))
        assertEquals(MediaTitle("(2012)", null), splitMediaTitle("(2012)"))
        assertEquals(MediaTitle("Ay Işığı (Dublaj)", null), splitMediaTitle("Ay Işığı (Dublaj)"))
    }
}
