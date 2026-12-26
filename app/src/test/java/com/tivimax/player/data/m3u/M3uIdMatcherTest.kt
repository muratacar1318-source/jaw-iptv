package com.tivimax.player.data.m3u

import org.junit.Assert.assertEquals
import org.junit.Test

class M3uIdMatcherTest {
    private fun item(id: Int, name: String, address: String, group: String = "Ulusal") =
        M3uIdMatcher.Item(id, name, group, address)

    private fun match(old: List<M3uIdMatcher.Item>, new: List<M3uIdMatcher.Item>): Map<Int, Int> =
        M3uIdMatcher(old).apply { new.forEach { offer(it) } }.result()

    @Test
    fun `sifre degisince kanal yeni kimligiyle eslesir`() {
        val moved = match(
            listOf(item(1, "TRT 1", "http://s.example/live/ali/eski/101.ts")),
            listOf(item(9, "TRT 1", "http://s.example/live/ali/yeni/101.ts"), item(8, "TRT 2", "http://s.example/live/ali/yeni/102.ts"))
        )
        assertEquals(mapOf(1 to 9), moved)
    }

    @Test
    fun `kimligi degismeyen kanala dokunulmaz`() {
        val same = item(1, "TRT 1", "http://s.example/101.ts")
        assertEquals(emptyMap<Int, Int>(), match(listOf(same), listOf(same, item(2, "TRT 1", "http://s.example/102.ts"))))
    }

    @Test
    fun `ayni adli kanallar adresin son parcasiyla ayrilir`() {
        val moved = match(
            listOf(item(1, "TRT 1", "http://s.example/eski/101.ts?t=1")),
            listOf(item(8, "TRT 1", "http://s.example/yeni/202.ts?t=2"), item(9, "TRT 1", "http://s.example/yeni/101.ts?t=2|User-Agent=X"))
        )
        assertEquals(mapOf(1 to 9), moved)
    }

    @Test
    fun `son parca ise yaramazsa grup ve ad kullanilir`() {
        val moved = match(
            listOf(item(1, "Kanal", "http://a.example/x/index.m3u8", "Spor"), item(2, "Tek", "http://a.example/y", "Haber")),
            listOf(
                item(8, "Kanal", "http://b.example/p/index.m3u8", "Haber"),
                item(9, "Kanal", "http://b.example/q/index.m3u8", "Spor"),
                item(7, " tek ", "http://b.example/z", "Belgesel")
            )
        )
        assertEquals(mapOf(1 to 9, 2 to 7), moved)
    }

    @Test
    fun `birden cok karsiligi olan ya da kalkan kanal eslenmez`() {
        val moved = match(
            listOf(item(1, "Kanal", "http://a.example/1"), item(2, "Kalkan", "http://a.example/2")),
            listOf(item(8, "Kanal", "http://b.example/8"), item(9, "Kanal", "http://b.example/9"))
        )
        assertEquals(emptyMap<Int, Int>(), moved)
    }
}
