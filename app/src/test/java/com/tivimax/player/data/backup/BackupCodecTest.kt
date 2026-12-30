package com.tivimax.player.data.backup

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    private fun errorOf(text: String): String =
        assertThrows(BackupException::class.java) { BackupCodec.decode(text) }.userMessage

    @Test
    fun `butun turler yazilip aynen okunur`() {
        val values = mapOf(
            "metin" to "Çağrı \"ğüş\"\n<İ>",
            "sayi" to 24,
            "uzun" to 9_000_000_000_123L,
            "acik" to true,
            "ondalik" to 1.5f,
            "cift" to 2.25,
            "kume" to setOf("1", "2")
        )
        val backup = BackupCodec.decode(BackupCodec.encode(values, "3.0.0", 1_800_000_000_000L))
        assertEquals(values, backup.values)
        assertEquals(1_800_000_000_000L, backup.createdAtMs)
    }

    @Test
    fun `yabanci dosya reddedilir`() {
        val expected = "Bu dosya bir JAW IPTV yedeği değil."
        for (text in listOf("", "merhaba", "[]", "{}", "#EXTM3U\n#EXTINF:-1,Kanal", "{\"app\":\"baska\",\"format\":1,\"entries\":[]}", "{\"app\":{}}")) {
            assertEquals(expected, errorOf(text))
        }
    }

    @Test
    fun `yarim kalmis yedek bozuk sayilir`() {
        val full = BackupCodec.encode(mapOf("app_theme" to "AMOLED"), "3.0.0", 1L)
        assertEquals("Yedek dosyası bozuk ya da eksik.", errorOf(full.dropLast(10)))
        assertEquals("Yedek dosyası bozuk ya da eksik.", errorOf("{\"app\":\"jaw-iptv\",\"format\":1}"))
    }

    @Test
    fun `daha yeni bicim reddedilir`() {
        assertTrue(errorOf("{\"app\":\"jaw-iptv\",\"format\":2,\"entries\":[]}").contains("güncelle"))
    }

    @Test
    fun `asiri buyuk dosya okunmadan reddedilir`() {
        val big = ByteArrayInputStream(ByteArray(BackupCodec.MAX_BYTES + 1))
        assertThrows(BackupException::class.java) { BackupCodec.readText(big) }
        assertEquals("ğ", BackupCodec.readText(ByteArrayInputStream("ğ".toByteArray())))
    }

    @Test
    fun `taninmayan tur ve turu uymayan kayit atlanir`() {
        val text = """{"app":"jaw-iptv","format":1,"entries":[
            {"key":"a","type":"tarih","value":"x"},
            {"key":"b","type":"int","value":"x"},
            {"key":"c","type":"bool","value":1},
            {"key":"d","type":"stringSet","value":"x"},
            {"key":"e","type":"string"},
            {"type":"string","value":"x"},
            7,
            {"key":"f","type":"stringSet","value":["1",2,null]},
            {"key":"g","type":"string","value":"tamam"}
        ]}"""
        assertEquals(mapOf("f" to setOf("1"), "g" to "tamam"), BackupCodec.decode(text).values)
    }
}
