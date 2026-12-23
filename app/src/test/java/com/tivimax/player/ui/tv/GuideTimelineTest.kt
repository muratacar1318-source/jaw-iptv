package com.tivimax.player.ui.tv

import com.tivimax.player.ui.tv.guide.GuideBlock
import com.tivimax.player.ui.tv.guide.GuideProgram
import com.tivimax.player.ui.tv.guide.GuideTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideTimelineTest {
    private val slot = GuideTimeline.SLOT_SEC
    private val base = 1_000_000L * slot
    private val now = base + 600
    private val home = GuideTimeline.home(now)

    private fun program(startMin: Int, endMin: Int, archive: Boolean = false) =
        GuideProgram(base + startMin * 60L, base + endMin * 60L, "P$startMin", hasArchive = archive)

    private fun blocks(vararg programs: GuideProgram): List<GuideBlock> =
        GuideTimeline.blocks(programs.toList(), base - 6 * 3600L, base + 8 * 3600L)

    @Test
    fun `bosluklar doldurulur ve kutucuklar bitisik olur`() {
        val result = blocks(program(0, 30), program(60, 90))
        assertEquals(listOf(null, "P0", null, "P60", null), result.map { it.program?.title })
        result.zipWithNext().forEach { (a, b) -> assertEquals(a.endSec, b.startSec) }
    }

    @Test
    fun `cakisan programlar ust uste binmez`() {
        val result = blocks(program(0, 45), program(30, 60), program(10, 20))
        result.zipWithNext().forEach { (a, b) -> assertEquals(a.endSec, b.startSec) }
        assertEquals(listOf("P0", "P30"), result.mapNotNull { it.program?.title })
    }

    @Test
    fun `program bilgisi olmayan kanalda tek bos kutucuk vardir`() {
        assertEquals(1, blocks().size)
        assertNull(blocks().single().program)
    }

    @Test
    fun `sag sonraki programa gider, pencere gerekmedikce kaymaz`() {
        val moved = GuideTimeline.moveRight(home, blocks(program(0, 30), program(30, 90)), now)
        assertEquals(base + 30 * 60L, moved.anchorSec)
        assertEquals(base, moved.windowStartSec)
    }

    @Test
    fun `sag ekran disindaki programa gidince zaman kayar`() {
        val list = blocks(program(0, 120), program(120, 180))
        val moved = GuideTimeline.moveRight(home, list, now)
        assertEquals(base + 120 * 60L, moved.anchorSec)
        assertTrue(moved.windowStartSec > base)
        assertTrue(moved.anchorSec in moved.windowStartSec until moved.windowStartSec + GuideTimeline.WINDOW_SEC)
    }

    @Test
    fun `cok uzun programda sag once zamani kaydirir`() {
        val moved = GuideTimeline.moveRight(home, blocks(program(0, 400)), now)
        assertEquals(base + 2 * slot, moved.windowStartSec)
        assertEquals("P0", GuideTimeline.blockAt(blocks(program(0, 400)), moved.anchorSec)?.program?.title)
    }

    @Test
    fun `sag sol ayni programa geri getirir`() {
        val list = blocks(program(0, 30), program(30, 90), program(90, 150), program(150, 200))
        var cursor = home
        repeat(3) { cursor = GuideTimeline.moveRight(cursor, list, now) }
        assertEquals("P150", GuideTimeline.blockAt(list, cursor.anchorSec)?.program?.title)
        repeat(3) { cursor = GuideTimeline.moveLeft(cursor, list, now, now)!! }
        assertEquals("P0", GuideTimeline.blockAt(list, cursor.anchorSec)?.program?.title)
        assertEquals(home, cursor)
    }

    @Test
    fun `yayindaki programdan sola basinca arsiv yoksa gruplar acilir`() {
        assertNull(GuideTimeline.moveLeft(home, blocks(program(-60, 0), program(0, 30)), now, now))
    }

    @Test
    fun `arsivli kanalda sola basinca gecmise gider`() {
        val list = blocks(program(-60, 0, archive = true), program(0, 30))
        val past = GuideTimeline.moveLeft(home, list, now, now - 3 * 86_400L)
        assertNotNull(past)
        assertEquals(base - 3600L, past!!.anchorSec)
        assertEquals(base - 3600L, past.windowStartSec)
        assertEquals(home, GuideTimeline.moveRight(past, list, now))
    }

    @Test
    fun `arsivde boslugun otesindeki programa atlanir`() {
        val list = blocks(program(-180, -120, archive = true), program(-90, 0, archive = true), program(0, 30))
        val oldest = now - 3 * 86_400L
        val first = GuideTimeline.moveLeft(home, list, now, oldest)!!
        assertEquals(base - 90 * 60L, first.anchorSec)
        val second = GuideTimeline.moveLeft(first, list, now, oldest)!!
        assertEquals(base - 180 * 60L, second.anchorSec)
        assertEquals(base - 180 * 60L, second.windowStartSec)
    }

    @Test
    fun `gecmiste solda bilgi yoksa zaman bir saat geri kayar`() {
        val list = blocks(program(-60, 0, archive = true), program(0, 30))
        val past = home.copy(anchorSec = base - 3600L, windowStartSec = base - 3600L)
        val moved = GuideTimeline.moveLeft(past, list, now, now - 3 * 86_400L)
        assertEquals(past.copy(anchorSec = base - 7200L, windowStartSec = base - 7200L), moved)
    }

    @Test
    fun `gecmiste en eski ana gelinince gruplar acilir`() {
        val list = blocks(program(-60, 0, archive = true), program(0, 30))
        val past = home.copy(anchorSec = base - 3600L, windowStartSec = base - 3600L)
        assertNull(GuideTimeline.moveLeft(past, list, now, base - 3600L))
    }

    @Test
    fun `yayindaki programin solunda yalniz bosluk varsa gruplar acilir`() {
        assertNull(GuideTimeline.moveLeft(home, blocks(program(0, 30)), now, now - 3 * 86_400L))
    }

    @Test
    fun `sag bilginin bittigi yirmi dort saatte durur`() {
        val hourly = (0 until 30).map { program(it * 60, it * 60 + 60) }
        val list = GuideTimeline.blocks(hourly, base - 6 * 3600L, base + 40 * 3600L)
        var cursor = home
        repeat(60) { cursor = GuideTimeline.moveRight(cursor, list, now) }
        assertEquals("P${23 * 60}", GuideTimeline.blockAt(list, cursor.anchorSec)?.program?.title)
        assertTrue(cursor.windowStartSec + GuideTimeline.WINDOW_SEC <= GuideTimeline.floorSlot(now + 24 * 3600L))
    }

    @Test
    fun `satir degisince zaman noktasi korunur ve sinirda durur`() {
        val cursor = home.copy(anchorSec = base + 5000)
        assertEquals(cursor.copy(row = 1), GuideTimeline.moveRow(cursor, 1, 3))
        assertEquals(2, GuideTimeline.moveRow(cursor, 10, 3).row)
        assertEquals(0, GuideTimeline.moveRow(cursor, -1, 3).row)
    }

    @Test
    fun `kalan sure metni`() {
        assertEquals("1 dk kaldı", GuideTimeline.remainingText(now + 20, now))
        assertEquals("59 dk kaldı", GuideTimeline.remainingText(now + 59 * 60, now))
        assertEquals("1 sa kaldı", GuideTimeline.remainingText(now + 3600, now))
        assertEquals("1 sa 5 dk kaldı", GuideTimeline.remainingText(now + 3900, now))
        assertEquals("", GuideTimeline.remainingText(now - 1, now))
    }
}
