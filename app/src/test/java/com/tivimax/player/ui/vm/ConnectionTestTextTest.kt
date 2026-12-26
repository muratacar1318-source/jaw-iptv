package com.tivimax.player.ui.vm

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionTestTextTest {
    @Test
    fun `hiz ve sunucu birlikte yazilir`() {
        assertEquals("İnternet hızın 48 Mbps: 4K için yeterli.\nYayın sunucusu iyi yanıt veriyor (120 ms).", ConnectionTestText.result(47.6, 120))
        assertEquals("İnternet hızın 2,5 Mbps: yayınlar takılabilir.\nYayın sunucusu yavaş yanıt veriyor (900 ms).", ConnectionTestText.result(2.5, 900))
    }

    @Test
    fun `sorunun nerede oldugu soylenir`() {
        assertEquals(
            "İnternet hızın 20 Mbps: Full HD için rahat.\nİnternetin çalışıyor ama yayın sunucusuna ulaşılamadı. Biraz sonra tekrar dene.",
            ConnectionTestText.result(20.0, null)
        )
        assertEquals("Yayın sunucusu orta hızda yanıt veriyor (200 ms). İnternet hızı ölçülemedi.", ConnectionTestText.result(null, 200))
        assertEquals("Bağlantı kurulamadı. İnternetini kontrol et.", ConnectionTestText.result(null, null))
    }
}
