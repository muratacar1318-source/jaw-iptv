package com.tivimax.player.ui.vm

import com.tivimax.player.data.local.dao.EpgProgramMatch
import com.tivimax.player.data.local.entity.EpgProgramEntity
import com.tivimax.player.data.model.LiveStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class ProgramDiscoveryTest {
    private val zone = TimeZone.getTimeZone("GMT+3")

    private fun channel(id: Int, name: String, epgId: String? = "k$id", category: String = "1") =
        LiveStream(streamId = id, name = name, epgChannelId = epgId, categoryId = category)

    private fun match(id: Long, epgId: String, startMs: Long, title: String) = EpgProgramMatch(id, epgId, startMs, title)

    private fun program(epgId: String, title: String = "Program") =
        EpgProgramEntity(channelEpgId = epgId, startMs = 0L, endMs = 100L, title = title)

    private fun time(day: Int, hour: Int, minute: Int): Long = Calendar.getInstance(zone, Locale.ROOT).apply {
        clear()
        set(2026, Calendar.DECEMBER, day, hour, minute)
    }.timeInMillis

    @Test
    fun `kalite, yedek ve ulke eki kanal adindan atilir`() {
        val names = listOf("TRT 1", "TRT 1 HD", "TR: TRT 1 FHD (Yedek 2)", "TR | TRT 1 H.265", "TRT 1 1080p 50 FPS", "TRT 1 ᴴᴰ")
        assertEquals(setOf("trt1"), names.map { ProgramDiscovery.baseChannelName(it) }.toSet())
    }

    @Test
    fun `farkli kanallar ayni ada inmez, yalniz kalite yazan ad bos kalmaz`() {
        assertNotEquals(ProgramDiscovery.baseChannelName("Spor 1 HD"), ProgramDiscovery.baseChannelName("Spor 2 HD"))
        assertNotEquals(ProgramDiscovery.baseChannelName("TV 8"), ProgramDiscovery.baseChannelName("TV 8,5"))
        assertTrue(ProgramDiscovery.baseChannelName("4K").isNotEmpty())
    }

    @Test
    fun `ayni program kanalin baska kalitesinde tek sonuc olur`() {
        val channels = ProgramDiscovery.channelsByEpgId(
            listOf(channel(1, "TRT 1 Yedek", "TRT1.tr"), channel(2, "TRT 1 HD", "trt1.tr"), channel(3, "TRT 1 FHD", "trt1fhd.tr"), channel(4, "Kanal D", "kanald"))
        )
        val merged = ProgramDiscovery.merge(
            listOf(
                match(1, "trt1.tr", 60_000L, "Gönül Dağı"),
                match(2, "trt1fhd.tr", 60_000L, "GÖNÜL DAĞI"),
                match(3, "kanald", 60_000L, "Gönül Dağı"),
                match(4, "trt1.tr", 900_000L, "Gönül Dağı")
            ),
            { channels[it].orEmpty() }
        )
        assertEquals(listOf(1L, 3L, 4L), merged.map { it.first.id })
        // Yedek kanal öne geçmez
        assertEquals(listOf(2, 1, 3), merged.first().second.map { it.streamId })
    }

    @Test
    fun `kanali gorunmeyen program elenir ve sinir asilmaz`() {
        val matches = (1L..100L).map { match(it, if (it % 2 == 0L) "acik" else "kilitli", it * 60_000L, "Haber") }
        val merged = ProgramDiscovery.merge(matches, { if (it == "acik") listOf(channel(1, "A")) else emptyList() }, limit = 10)
        assertEquals((2L..20L step 2).toList(), merged.map { it.first.id })
    }

    @Test
    fun `en cok izlenen kategoriler son izlenenlere agirlik verir`() {
        val favorites = listOf(channel(1, "A", category = "f"), channel(2, "B", category = "f"), channel(3, "C", category = "f"))
        val recents = listOf(channel(4, "D", category = "r"), channel(5, "E", category = "r"))
        assertEquals(listOf("r", "f"), ProgramDiscovery.topCategories(favorites, recents))
        assertTrue(ProgramDiscovery.topCategories(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun `simdi yayinda favoriler rafi doldurmaz, kategoriden de kanal girer`() {
        val favorites = (1..30).map { channel(it, "Favori $it", category = "f") }
        val others = (101..110).map { channel(it, "Kanal $it", category = "f") }
        val all = others + favorites
        val programs = all.associate { "k${it.streamId}" to program("k${it.streamId}") }
        val picked = ProgramDiscovery.pickOnNow(ProgramDiscovery.onNowSources(favorites, emptyList(), all), programs)
        assertEquals(ProgramDiscovery.MAX_ON_NOW, picked.size)
        assertEquals((1..8).toList() + (101..104).toList(), picked.take(12).map { it.channel.streamId })
        assertEquals(picked.size, picked.map { it.channel.streamId }.toSet().size)
    }

    @Test
    fun `simdi yayinda programi olmayan ve tekrar eden kanal girmez`() {
        val source = listOf(channel(1, "TRT 1 HD"), channel(2, "TRT 1 FHD"), channel(3, "Kanal D"), channel(4, "Star", null))
        val picked = ProgramDiscovery.pickOnNow(listOf(source), mapOf("k1" to program("k1"), "k2" to program("k2"), "k3" to program("k3", " ")))
        assertEquals(listOf(1), picked.map { it.channel.streamId })
    }

    @Test
    fun `ilerleme sifir ile bir arasinda kalir`() {
        val item = OnNowItem(channel(1, "A"), program("k1"))
        assertEquals(0.25f, item.progressAt(25L), 0.001f)
        assertEquals(1f, item.progressAt(500L), 0f)
        assertEquals(0f, item.progressAt(-5L), 0f)
    }

    @Test
    fun `program saati bugun, yarin ve gun adiyla yazilir`() {
        val now = time(30, 19, 0) // Çarşamba
        val hour = 3_600_000L
        fun label(start: Long) = ProgramTimeText.label(start, start + hour, now, zone)
        assertEquals("Şimdi", label(time(30, 18, 30)))
        assertEquals("Şimdi", label(now))
        assertEquals("Bugün 20.00", label(time(30, 20, 0)))
        assertEquals("Yarın 00.05", label(time(31, 0, 5)))
        // Yıl dönümünde gün adı doğru kalır (32 Aralık = 1 Ocak Cuma)
        assertEquals("Cuma 21.30", label(time(32, 21, 30)))
        assertEquals("20.00 – 21.00", ProgramTimeText.range(time(30, 20, 0), time(30, 21, 0), zone))
    }
}
