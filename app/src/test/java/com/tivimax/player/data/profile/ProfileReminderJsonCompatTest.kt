package com.tivimax.player.data.profile

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.tivimax.player.data.reminder.ProgramReminder
import com.tivimax.player.data.reminder.ReminderRules
import org.junit.Assert.assertEquals
import org.junit.Test

/** G-048: v2.4.0 yayınında (R8) kısa adlarla yazılmış profil ve hatırlatıcılar okunmaya devam etmeli. */
class ProfileReminderJsonCompatTest {
    private fun keys(json: String): Set<String> = JsonParser.parseString(json).asJsonArray[0].asJsonObject.keySet()

    @Test
    fun `kisa anahtarli profil okunur, gercek adlarla yazilir`() {
        val list = ProfileRepository.parseProfiles(
            """[{"a":"main","b":"Ana profil","c":0,"d":false},{"a":"ab12","b":"Ece","c":2,"d":true}]"""
        )
        assertEquals(Profile("ab12", "Ece", 2, true), list[1])
        val json = Gson().toJson(list)
        assertEquals(setOf("id", "name", "colorIndex", "isKids"), keys(json))
        assertEquals(list, ProfileRepository.parseProfiles(json))
    }

    @Test
    fun `kisa anahtarli hatirlatici okunur, gercek adlarla yazilir`() {
        val list = ReminderRules.fromJson("""[{"a":5,"b":"Kanal","c":"Maç","d":1000,"e":2000}]""")
        assertEquals(listOf(ProgramReminder(5, "Kanal", "Maç", 1000L, 2000L)), list)
        val json = ReminderRules.toJson(list)
        assertEquals(setOf("streamId", "channelName", "title", "startMs", "endMs", "playlistId"), keys(json))
        assertEquals(list, ReminderRules.fromJson(json))
    }

    @Test
    fun `liste kimligi olmayan eski hatirlatici okunur`() {
        val list = ReminderRules.fromJson(
            """[{"streamId":5,"channelName":"Kanal","title":"Maç","startMs":1000,"endMs":2000}]"""
        )
        assertEquals("", list.single().playlistId)
        assertEquals(ProgramReminder(5, "Kanal", "Maç", 1000L, 2000L).hashCode(), list.single().hashCode())
    }

    @Test
    fun `liste kimligi yazilir ve geri okunur, anahtar degismez`() {
        val reminder = ProgramReminder(5, "Kanal", "Maç", 1000L, 2000L, playlistId = "liste-a")
        assertEquals(listOf(reminder), ReminderRules.fromJson(ReminderRules.toJson(listOf(reminder))))
        assertEquals("5:1000", reminder.key)
    }
}
