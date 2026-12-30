package com.tivimax.player.data.backup

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupKeysTest {
    /** Yeni bir ayar eklenip burada unutulursa kullanıcı onu yedekten geri alamaz; karar bilerek verilsin. */
    @Test
    fun `koddaki her ayar ya yedeklenir ya da bilerek disarida birakilir`() {
        val sources = listOf("src/main/java", "app/src/main/java").map { File(it, "com/tivimax/player/data") }.first { it.isDirectory }
        val patterns = listOf(
            Regex("""PreferencesKey\(\s*"([a-z0-9_]+)""""),
            Regex("""(?:keyFor|personalKey|profileKeys)\(\s*"([a-z0-9_]+)""""),
            Regex("""const val [A-Z_]+_BASE\s*=\s*"([a-z0-9_]+)"""")
        )
        val names = sources.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val text = file.readText()
            patterns.flatMap { pattern -> pattern.findAll(text).map { it.groupValues[1] }.toList() }
        }.toSet()
        assertTrue(names.size > 50)
        val forgotten = names.filter { it !in BackupKeys.RULES && it !in BackupKeys.EXCLUDED }
        assertTrue("BackupKeys içinde RULES ya da EXCLUDED listesine ekle: $forgotten", forgotten.isEmpty())
    }

    @Test
    fun `bir ayar iki listede birden olmaz`() {
        assertEquals(emptySet<String>(), BackupKeys.RULES.keys intersect BackupKeys.EXCLUDED)
    }

    @Test
    fun `ayar adi listeye ve profile ayrilir`() {
        fun parts(name: String) = BackupKeys.parse(name)?.let { Triple(it.base, it.playlistId, it.profileId) }
        assertEquals(Triple("fav_live", "default", "main"), parts("fav_live"))
        assertEquals(Triple("fav_live", "ab-12", "main"), parts("fav_live__ab-12"))
        assertEquals(Triple("fav_live", "default", "c3"), parts("fav_live__p_c3"))
        assertEquals(Triple("fav_live", "ab-12", "c3"), parts("fav_live__ab-12__p_c3"))
        assertNull(parts("fav_live__a__b__p_c3"))
    }

    @Test
    fun `sifre, cihaz turu ve turu uymayan deger yedege girmez`() {
        assertNull(BackupKeys.ruleFor("parental_pin", "1234"))
        assertNull(BackupKeys.ruleFor("device_mode", "TV"))
        assertNull(BackupKeys.ruleFor("playlist_full_sync__ab", 5L))
        assertNull(BackupKeys.ruleFor("bilinmeyen", "x"))
        assertNull(BackupKeys.ruleFor("app_theme", 5))
        assertNull(BackupKeys.ruleFor("app_theme__ab", "AMOLED"))
        assertNotNull(BackupKeys.ruleFor("app_theme", "AMOLED"))
        assertNotNull(BackupKeys.ruleFor("fav_vod__ab__p_c3", setOf("1")))
    }
}
