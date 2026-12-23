package com.tivimax.player.data.epg

import com.tivimax.player.data.local.entity.EpgProgramEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpgSyncPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val hour = 3600_000L
    private val now = 1_000 * hour

    private fun should(success: Long = 0L, failure: Long = 0L, has: Boolean = true, ignore: Boolean = false) =
        EpgSyncPolicy.shouldDownload(success, failure, has, ignore, now)

    @Test
    fun `rehber 12 saatte bir ya da bossa iner`() {
        assertTrue(should())
        assertFalse(should(success = now - 11 * hour))
        assertTrue(should(success = now - 13 * hour))
        assertTrue(should(success = now - hour, has = false))
    }

    @Test
    fun `basarisiz denemeden sonra 3 saat beklenir`() {
        assertFalse(should(failure = now - 2 * hour, has = false))
        assertTrue(should(failure = now - 3 * hour, has = false))
        assertTrue(should(failure = now - 2 * hour, has = false, ignore = true))
        assertTrue(should(failure = now + 5 * hour))
    }

    @Test
    fun `elle istek taze rehberi yeniden indirmez`() {
        assertFalse(should(success = now - hour, failure = now - 2 * hour, ignore = true))
    }

    @Test
    fun `yarida bozulan rehber eskisinin en az yarisiysa kabul edilir`() {
        assertTrue(EpgSyncPolicy.acceptPartial(1, 0))
        assertFalse(EpgSyncPolicy.acceptPartial(0, 0))
        assertTrue(EpgSyncPolicy.acceptPartial(50, 100))
        assertFalse(EpgSyncPolicy.acceptPartial(49, 100))
        assertFalse(EpgSyncPolicy.acceptPartial(50, 101))
    }

    @Test
    fun `ara dosya kayitlari aynen ve partilerle geri verir`() {
        val rows = (1..5).map {
            EpgProgramEntity(channelEpgId = "trt$it", startMs = it * 10L, endMs = it * 10L + 5, title = "Çağrı $it", description = if (it % 2 == 0) "açıklama ğüş" else null)
        }
        val staging = EpgStagingFile(tempFolder.newFile())
        staging.Writer().use { w -> rows.forEach { w.add(it) } }
        val batches = ArrayList<List<EpgProgramEntity>>()
        staging.readBatches(rows.size, 2) { batches.add(it) }
        assertEquals(listOf(2, 2, 1), batches.map { it.size })
        assertEquals(rows, batches.flatten())
    }
}
