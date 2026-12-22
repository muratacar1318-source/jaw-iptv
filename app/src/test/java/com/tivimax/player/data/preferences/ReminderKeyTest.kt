package com.tivimax.player.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hatırlatıcı kayıtlarının anahtar eşleşmesi: liste ya da profil silinince doğru kayıtlar bulunmalı. */
class ReminderKeyTest {
    private val base = "program_reminders_json"
    private fun key(playlistId: String, profileId: String) = UserPreferences.personalKey(base, playlistId, profileId)

    private val all = listOf(
        key("default", "main"),
        key("default", "cocuk"),
        key("liste1", "main"),
        key("liste1", "cocuk"),
        key("liste12", "main"),
        key("liste12", "misafir")
    )

    @Test
    fun `süzgeç yokken bütün hatırlatıcı kayıtları eşleşir, başka kayıtlar eşleşmez`() {
        assertTrue(all.all { UserPreferences.isReminderKey(it) })
        assertFalse(UserPreferences.isReminderKey("recent_live_channels_json"))
        assertFalse(UserPreferences.isReminderKey("program_reminders_json_eski"))
        assertFalse(UserPreferences.isReminderKey(UserPreferences.personalKey("fav_live", "liste1", "cocuk")))
    }

    @Test
    fun `liste süzgeci yalnız o listenin kayıtlarını bütün profilleriyle bulur`() {
        assertEquals(
            listOf(key("liste1", "main"), key("liste1", "cocuk")),
            all.filter { UserPreferences.isReminderKey(it, playlistId = "liste1") }
        )
        // Adı benzer başka liste karışmaz
        assertEquals(
            listOf(key("liste12", "main"), key("liste12", "misafir")),
            all.filter { UserPreferences.isReminderKey(it, playlistId = "liste12") }
        )
    }

    @Test
    fun `ilk liste silinince öteki listelerin kayıtları eşleşmez`() {
        assertEquals(
            listOf(key("default", "main"), key("default", "cocuk")),
            all.filter { UserPreferences.isReminderKey(it, playlistId = "default") }
        )
    }

    @Test
    fun `profil süzgeci o profilin bütün listelerdeki kayıtlarını bulur, ana profil hiç eşleşmez`() {
        assertEquals(
            listOf(key("default", "cocuk"), key("liste1", "cocuk")),
            all.filter { UserPreferences.isReminderKey(it, profileId = "cocuk") }
        )
        assertTrue(all.none { UserPreferences.isReminderKey(it, profileId = "main") })
        assertTrue(all.none { UserPreferences.isReminderKey(it, profileId = "") })
    }
}
