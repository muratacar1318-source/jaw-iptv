package com.tivimax.player.ui.catalog

import com.tivimax.player.data.playlist.Playlist
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnfinishedSetupStateTest {
    private fun playlist(isSynced: Boolean, lastSyncAt: String) = Playlist(
        id = "1", name = "Liste", serverUrl = "", username = "", password = "", dbName = "db",
        isSynced = isSynced, lastSyncAt = lastSyncAt
    )

    @Test
    fun `kanallardan sonra durdurulan kurulum yarim sayilir`() =
        assertTrue(isSetupUnfinished(playlist(isSynced = true, lastSyncAt = "")))

    @Test
    fun `tamamlanan ya da hic acilmayan liste yarim sayilmaz`() {
        assertFalse(isSetupUnfinished(playlist(isSynced = true, lastSyncAt = "24.12.2026 10:00")))
        assertFalse(isSetupUnfinished(playlist(isSynced = false, lastSyncAt = "")))
        assertFalse(isSetupUnfinished(null))
    }
}
