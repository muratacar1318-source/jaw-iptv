package com.tivimax.player.data.profile

import com.tivimax.player.data.preferences.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {

    @Test
    fun anaProfilEskiAnahtarlariAynenKullanir() {
        assertEquals("fav_live", UserPreferences.personalKey("fav_live", "default", "main"))
        assertEquals("fav_live__pl9", UserPreferences.personalKey("fav_live", "pl9", "main"))
        assertEquals("fav_live", UserPreferences.personalKey("fav_live", "default", ""))
    }

    @Test
    fun digerProfilAnahtarinaEkAlir() {
        assertEquals("fav_live__p_ab12", UserPreferences.personalKey("fav_live", "default", "ab12"))
        assertEquals("fav_live__pl9__p_ab12", UserPreferences.personalKey("fav_live", "pl9", "ab12"))
        assertEquals("watch_progress_json__p_ab12", UserPreferences.personalKey("watch_progress_json", "default", "ab12"))
    }

    @Test
    fun bosJsonTekAnaProfilVerir() {
        assertEquals(listOf(Profile(MAIN_PROFILE_ID, "Ana profil")), ProfileRepository.parseProfiles(null))
        assertEquals(listOf(Profile(MAIN_PROFILE_ID, "Ana profil")), ProfileRepository.parseProfiles(""))
        assertEquals(listOf(Profile(MAIN_PROFILE_ID, "Ana profil")), ProfileRepository.parseProfiles("[]"))
    }

    @Test
    fun bozukJsonTekAnaProfilVerir() {
        assertEquals(listOf(Profile(MAIN_PROFILE_ID, "Ana profil")), ProfileRepository.parseProfiles("{bozuk"))
    }

    @Test
    fun gecerliJsonOkunur() {
        val json = """[{"id":"main","name":"Ana profil","colorIndex":0,"isKids":false},{"id":"ab12","name":"Ece","colorIndex":2,"isKids":true}]"""
        val list = ProfileRepository.parseProfiles(json)
        assertEquals(2, list.size)
        assertEquals(Profile("ab12", "Ece", 2, true), list[1])
    }

    @Test
    fun altinciProfilEklenemez() {
        var list = ProfileRepository.defaultProfiles()
        for (i in 1..4) list = ProfileRepository.withAdded(list, "p$i", "Kişi $i", i, false)
        assertEquals(5, list.size)
        assertFalse(ProfileRepository.canAdd(list))
        val after = ProfileRepository.withAdded(list, "p5", "Altıncı", 0, false)
        assertSame(list, after)
        assertEquals(5, after.size)
    }

    @Test
    fun anaProfilSilinemez() {
        val list = ProfileRepository.withAdded(ProfileRepository.defaultProfiles(), "ab12", "Ece", 1, false)
        assertFalse(ProfileRepository.canRemove(MAIN_PROFILE_ID))
        assertSame(list, ProfileRepository.withRemoved(list, MAIN_PROFILE_ID))
        assertEquals(listOf(MAIN_PROFILE_ID), ProfileRepository.withRemoved(list, "ab12").map { it.id })
    }

    @Test
    fun adBosOlamazVeYirmiKarakteriGecmez() {
        assertNull(ProfileRepository.cleanName("   "))
        assertEquals("Ece", ProfileRepository.cleanName("  Ece "))
        assertEquals(20, ProfileRepository.cleanName("a".repeat(30))!!.length)
        val list = ProfileRepository.defaultProfiles()
        assertSame(list, ProfileRepository.withAdded(list, "x", "  ", 0, false))
    }

    @Test
    fun silinmisAktifKimlikAnaProfileDuser() {
        val list = ProfileRepository.withAdded(ProfileRepository.defaultProfiles(), "ab12", "Ece", 1, true)
        assertEquals("ab12", ProfileRepository.resolveActiveId(list, "ab12"))
        assertEquals(MAIN_PROFILE_ID, ProfileRepository.resolveActiveId(list, "silinmis"))
        assertEquals(MAIN_PROFILE_ID, ProfileRepository.resolveActiveId(list, null))
        assertTrue(list.first { it.id == "ab12" }.isKids)
    }
}
