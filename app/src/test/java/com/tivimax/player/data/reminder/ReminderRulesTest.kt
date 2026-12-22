package com.tivimax.player.data.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderRulesTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L

    private fun r(id: Int, startOffsetMin: Long) =
        ProgramReminder(id, "Kanal $id", "Maç $id", now + startOffsetMin * min, now + (startOffsetMin + 90) * min)

    @Test
    fun `başlamış ve 30 dakikadan eski kayıtlar temizlenir`() {
        val list = listOf(r(1, -31), r(2, -29), r(3, 10))
        val pruned = ReminderRules.prune(list, now)
        assertEquals(listOf(2, 3), pruned.map { it.streamId })
    }

    @Test
    fun `tekrarlar silinir ve başlangıca göre sıralanır`() {
        val list = listOf(r(3, 50), r(1, 10), r(1, 10))
        assertEquals(listOf(1, 3), ReminderRules.prune(list, now).map { it.streamId })
    }

    @Test
    fun `en fazla 100 hatırlatıcı`() {
        val full = (1..100).map { r(it, it.toLong()) }
        assertNull(ReminderRules.add(full, r(500, 5), now))
        val pruned = ReminderRules.prune(full + r(500, 500), now)
        assertEquals(100, pruned.size)
    }

    @Test
    fun `aynı hatırlatıcı ikinci kez eklenmez`() {
        val list = listOf(r(1, 10))
        val added = ReminderRules.add(list, r(1, 10), now)
        assertEquals(1, added!!.size)
        assertEquals(2, ReminderRules.add(list, r(2, 5), now)!!.size)
    }

    @Test
    fun `kaldırma anahtara göre`() {
        val list = listOf(r(1, 10), r(2, 10))
        assertEquals(listOf(2), ReminderRules.remove(list, r(1, 10).key).map { it.streamId })
    }

    @Test
    fun `alarm başlangıçtan 1 dakika önce, geçmişte kalıyorsa hemen`() {
        assertEquals(now + 9 * min, ReminderRules.triggerAtMs(r(1, 10), now))
        val soon = ProgramReminder(1, "K", "M", now + 20_000L, now + min)
        assertEquals(now, ReminderRules.triggerAtMs(soon, now))
        assertTrue(ReminderRules.shouldSchedule(soon, now))
        assertFalse(ReminderRules.shouldSchedule(r(1, -1), now))
    }

    @Test
    fun `yalnız başlamamış programa hatırlatıcı`() {
        assertTrue(ReminderRules.canRemind(now + 1, now))
        assertFalse(ReminderRules.canRemind(now, now))
    }

    @Test
    fun `json gidiş dönüş ve bozuk metin`() {
        val list = listOf(r(1, 10), r(2, 20))
        assertEquals(list, ReminderRules.fromJson(ReminderRules.toJson(list)))
        assertTrue(ReminderRules.fromJson("bozuk{").isEmpty())
        assertTrue(ReminderRules.fromJson(null).isEmpty())
        assertTrue(ReminderRules.fromJson("[{\"streamId\":5}]").isEmpty())
    }

    @Test
    fun `tam saatli alarm Android 12 öncesinde izinsiz, sonrasında izne bağlı`() {
        assertTrue(ReminderRules.useExactAlarm(sdkInt = 30, canScheduleExact = false))
        assertTrue(ReminderRules.useExactAlarm(sdkInt = 31, canScheduleExact = true))
        assertFalse(ReminderRules.useExactAlarm(sdkInt = 31, canScheduleExact = false))
        assertFalse(ReminderRules.useExactAlarm(sdkInt = 36, canScheduleExact = false))
    }

    @Test
    fun `silinen hatırlatıcılardan yalnız başka yerde kalmayanların alarmı kaldırılır`() {
        val removed = listOf(r(1, 10), r(2, 20), r(2, 20), r(3, 30))
        val remaining = listOf(r(2, 20).copy(title = "Başka listede aynı program"), r(4, 40))
        assertEquals(listOf(1, 3), ReminderRules.orphaned(removed, remaining).map { it.streamId })
    }

    @Test
    fun `silinecek kayıt yoksa ya da hepsi başka yerde duruyorsa alarm kaldırılmaz`() {
        assertTrue(ReminderRules.orphaned(emptyList(), listOf(r(1, 10))).isEmpty())
        assertTrue(ReminderRules.orphaned(listOf(r(1, 10)), listOf(r(1, 10))).isEmpty())
        // Aynı kanalın başka saatteki programı ayrı hatırlatıcıdır
        assertEquals(1, ReminderRules.orphaned(listOf(r(1, 10)), listOf(r(1, 20))).size)
    }

    @Test
    fun `istek kodu kanal ve başlangıca göre sabit`() {
        assertEquals(r(1, 10).requestCode, r(1, 10).copy(title = "Başka").requestCode)
        assertFalse(r(1, 10).requestCode == r(1, 20).requestCode)
    }
}
