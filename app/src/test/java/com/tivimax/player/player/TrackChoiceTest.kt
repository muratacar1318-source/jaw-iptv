package com.tivimax.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackChoiceTest {
    private val tr = PickedTrack("tur", "Türkçe")
    private val en = PickedTrack("eng", "İngilizce")

    private fun track(language: String, name: String, index: Int = 0) =
        TrackInfo("$index", name, language, isSelected = false, formatIndex = index, groupIndex = index)

    private val normalize = { language: String, name: String ->
        if (language == "tur" || name.startsWith("Türk")) "tr" else if (language == "eng") "en" else ""
    }

    @Test
    fun `yeni film onceki filmin secimini almaz`() {
        val memory = TrackChoiceMemory()
        memory.startContent(isLive = false, seriesId = null)
        memory.turnSubtitleOff()
        assertTrue(memory.current.subtitleOff)
        memory.startContent(isLive = false, seriesId = null)
        assertEquals(TrackChoice(), memory.current)
    }

    @Test
    fun `dizide secim sonraki bolume tasinir baska diziye tasinmaz`() {
        val memory = TrackChoiceMemory()
        memory.startContent(isLive = false, seriesId = 7)
        memory.pickAudio(en, ruleChangedSubtitle = false)
        memory.pickSubtitle(tr)
        memory.startContent(isLive = false, seriesId = 8)
        assertEquals(TrackChoice(), memory.current)
        memory.startContent(isLive = false, seriesId = 7)
        assertEquals(TrackChoice(audio = en, subtitle = tr), memory.current)
        memory.turnSubtitleOff()
        memory.startContent(isLive = false, seriesId = 7)
        assertEquals(TrackChoice(audio = en, subtitleOff = true), memory.current)
    }

    @Test
    fun `ses degisince kural altyaziyi degistirdiyse eski altyazi secimi birakilir`() {
        val memory = TrackChoiceMemory()
        memory.startContent(isLive = false, seriesId = 7)
        memory.pickSubtitle(tr)
        memory.pickAudio(tr, ruleChangedSubtitle = true)
        assertEquals(TrackChoice(audio = tr), memory.current)
    }

    @Test
    fun `canlida yalniz kapali altyazi sonraki kanala tasinir`() {
        val memory = TrackChoiceMemory()
        memory.startContent(isLive = true, seriesId = null)
        memory.pickAudio(en, ruleChangedSubtitle = false)
        memory.turnSubtitleOff()
        memory.startContent(isLive = false, seriesId = null)
        assertEquals(TrackChoice(), memory.current)
        memory.startContent(isLive = true, seriesId = null)
        assertEquals(TrackChoice(subtitleOff = true), memory.current)
        memory.pickSubtitle(tr)
        memory.startContent(isLive = true, seriesId = null)
        assertEquals(TrackChoice(), memory.current)
    }

    @Test
    fun `ayar degisince secimler unutulur`() {
        val memory = TrackChoiceMemory()
        memory.startContent(isLive = false, seriesId = 7)
        memory.pickSubtitle(tr)
        memory.clear()
        memory.startContent(isLive = false, seriesId = 7)
        assertEquals(TrackChoice(), memory.current)
    }

    @Test
    fun `elle secim kuraldan kural ayardan once gelir`() {
        val none = TrackChoice()
        assertEquals(TextPreference(true, null), TrackChoicePolicy.text(TrackChoice(subtitleOff = true), false, "tr"))
        assertEquals(TextPreference(false, "tur"), TrackChoicePolicy.text(TrackChoice(subtitle = tr), true, "none"))
        assertEquals(TextPreference(true, null), TrackChoicePolicy.text(none, true, "tr"))
        assertEquals(TextPreference(true, null), TrackChoicePolicy.text(none, false, "none"))
        assertEquals(TextPreference(false, "tr"), TrackChoicePolicy.text(none, false, "tr"))
        assertEquals(TextPreference(false, null), TrackChoicePolicy.text(none, false, "auto"))
        assertEquals("eng", TrackChoicePolicy.audioLanguage(TrackChoice(audio = en), "tr"))
        assertEquals("tr", TrackChoicePolicy.audioLanguage(TrackChoice(audio = PickedTrack("und", "Ses #1")), "tr"))
        assertNull(TrackChoicePolicy.audioLanguage(none, "auto"))
    }

    @Test
    fun `sonraki bolumde once aynisi sonra ayni dil bulunur`() {
        val forced = track("tur", "Türkçe (zorunlu)", 0)
        val full = track("tur", "Türkçe", 1)
        assertEquals(full, TrackChoicePolicy.find(listOf(forced, full), tr, normalize))
        assertEquals(forced, TrackChoicePolicy.find(listOf(track("eng", "İngilizce", 1), forced), tr, normalize))
        assertNull(TrackChoicePolicy.find(listOf(track("eng", "İngilizce")), tr, normalize))
        // Dili belirsiz ve aynı adlı parçalardan hangisinin seçildiği bilinemez
        val unknown = listOf(track("und", "Ses #1", 0), track("und", "Ses #1", 1))
        assertNull(TrackChoicePolicy.find(unknown, PickedTrack("und", "Ses #1"), normalize))
    }
}
