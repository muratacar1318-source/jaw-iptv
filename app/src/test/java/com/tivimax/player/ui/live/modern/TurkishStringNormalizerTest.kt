package com.tivimax.player.ui.live.modern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurkishStringNormalizerTest {

    @Test
    fun testNormalizeTurkishCharacters() {
        val input = "Şemsiye İSTANBUL Ğalle Üzüm Ördek Çiçek"
        val normalized = TurkishStringNormalizer.normalize(input)
        assertEquals("semsiye istanbul galle uzum ordek cicek", normalized)
    }

    @Test
    fun testMatchesWithTurkishDotlessI() {
        assertTrue(TurkishStringNormalizer.matches("Isparta", "isparta"))
        assertTrue(TurkishStringNormalizer.matches("İstanbul", "istanbul"))
        assertTrue(TurkishStringNormalizer.matches("Süper Lig", "super lig"))
        assertTrue(TurkishStringNormalizer.matches("ÇARŞAMBA", "carsamba"))
    }

    @Test
    fun testMatchesCircumflexLetters() {
        assertTrue(TurkishStringNormalizer.matches("Hikâye", "hikaye"))
        assertTrue(TurkishStringNormalizer.matches("Hikaye", "hikâye"))
        assertEquals("hikaye milli sukut", TurkishStringNormalizer.normalize("HİKÂYE MİLLÎ SÜKÛT"))
    }

    @Test
    fun testMatchesNegativeCase() {
        assertFalse(TurkishStringNormalizer.matches("Fenerbahçe", "Galatasaray"))
    }

    @Test
    fun testMatchesBlankQuery() {
        assertTrue(TurkishStringNormalizer.matches("Herhangi bir metin", ""))
        assertTrue(TurkishStringNormalizer.matches("Herhangi bir metin", "   "))
    }
}

class TurkishGlobPatternTest {

    @Test
    fun bosSorguBosDesenVerir() {
        assertEquals("", TurkishStringNormalizer.toGlobPattern("   "))
    }

    @Test
    fun turkceHarflerButunBicimleriyleEslesir() {
        assertEquals(
            "*[cCçÇ][oOöÖ][cCçÇ][uUüÜûÛ][kK]*",
            TurkishStringNormalizer.toGlobPattern("çocuk")
        )
        // I, İ, ı, i aynı sınıfa düşer
        assertEquals(
            TurkishStringNormalizer.toGlobPattern("ışık"),
            TurkishStringNormalizer.toGlobPattern("IŞIK")
        )
        assertEquals(
            TurkishStringNormalizer.toGlobPattern("isik"),
            TurkishStringNormalizer.toGlobPattern("İŞİK")
        )
    }

    @Test
    fun ozelDesenKarakterleriDuzYaziSayilir() {
        assertEquals("*[*][?][[]]1 -*", TurkishStringNormalizer.toGlobPattern("*?[]1 -"))
    }

    @Test
    fun onekDeseniAdinBasindanEslesir() {
        assertEquals("[iIıİîÎ][tT]*", TurkishStringNormalizer.toGlobPrefixPattern("it"))
        // Aranan yıldız karakteri korunur, yalnız baştaki joker atılır
        assertEquals("[*][aAâÂ]*", TurkishStringNormalizer.toGlobPrefixPattern("*a"))
        assertEquals("", TurkishStringNormalizer.toGlobPrefixPattern("  "))
    }
}
