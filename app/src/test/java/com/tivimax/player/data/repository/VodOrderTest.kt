package com.tivimax.player.data.repository

import com.tivimax.player.data.local.entity.VodStreamEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class VodOrderTest {
    // Veritabanı sırası (kimliğe göre), listedeki sıradan farklı
    private val rows = listOf(
        VodStreamEntity(streamId = 5, num = 2),
        VodStreamEntity(streamId = 300, num = 3),
        VodStreamEntity(streamId = 900, num = 1)
    )

    @Test
    fun `m3u varsayilan sirada listedeki yere gore dizilir`() {
        val ordered = XtreamRepository.orderVodRows(rows, isM3u = true, sort = "DEFAULT")
        assertEquals(listOf(900, 5, 300), ordered.map { it.streamId })
    }

    @Test
    fun `m3u secilmis siralamaya dokunulmaz`() {
        assertEquals(rows, XtreamRepository.orderVodRows(rows, isM3u = true, sort = "NAME_ASC"))
    }

    @Test
    fun `xtream sirasi degismez`() {
        assertEquals(rows, XtreamRepository.orderVodRows(rows, isM3u = false, sort = "DEFAULT"))
    }
}
