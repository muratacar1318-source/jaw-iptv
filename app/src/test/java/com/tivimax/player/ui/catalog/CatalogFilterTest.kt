package com.tivimax.player.ui.catalog

import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogFilterTest {
    private fun movie(id: Int, name: String, rating: String? = null, rating5: Double? = null) =
        VodStream(streamId = id, name = name, rating = rating, rating5Based = rating5)

    private fun matches(filter: CatalogFilter, movie: VodStream, seen: Set<Int> = emptySet()) =
        filter.matches(movie, CatalogReader.movies(), seen)

    @Test
    fun `yil adin sonundaki parantezden okunur`() {
        assertEquals(2024, titleYear("Baskı (2024) "))
        assertEquals(1999, titleYear("Matrix [1999]"))
        assertNull(titleYear("Blade Runner 2049"))
        assertNull(titleYear(""))
    }

    @Test
    fun `tarihin yili bicimden bagimsiz bulunur`() {
        assertEquals(2019, dateYear("2019-03-12"))
        assertEquals(2019, dateYear("12.03.2019"))
        assertNull(dateYear("120199"))
        assertNull(dateYear(null))
    }

    @Test
    fun `puan virgullu, bolulu ya da bes uzerinden olabilir`() {
        assertEquals(7.5f, ratingOutOfTen("7,5", null), 0.001f)
        assertEquals(8f, ratingOutOfTen("8/10", 1.0), 0.001f)
        assertEquals(6f, ratingOutOfTen("0", 3.0), 0.001f)
        assertEquals(0f, ratingOutOfTen("yok", null), 0.001f)
    }

    @Test
    fun `turler turkce tek ada iner`() {
        assertEquals(listOf("Aksiyon", "Macera", "Bilim kurgu", "Fantastik"), GenreNames.split("Action & Adventure, Sci-Fi/Fantasy"))
        assertEquals(listOf("Dram", "Suç"), GenreNames.split("DRAMA / Dram , SUÇ"))
        assertEquals(listOf("Aksiyon", "Macera"), GenreNames.split("Aksiyon ve Macera"))
        assertEquals(listOf("Doğa üstü"), GenreNames.split("Doğa Üstü, N/A, -"))
        assertEquals(emptyList<String>(), GenreNames.split(" , "))
    }

    @Test
    fun `farkli basliklarin hepsi, ayni basliktan biri tutmalidir`() {
        val filter = CatalogFilter(years = setOf(YearSpan(2024), YearSpan(1990, 1999)), minRating = 7)
        assertTrue(matches(filter, movie(1, "A (2024)", "7.1")))
        assertTrue(matches(filter, movie(2, "B (1994)", rating5 = 4.0)))
        assertFalse(matches(filter, movie(3, "C (2024)", "6.9")))
        assertFalse(matches(filter, movie(4, "D (2005)", "9")))
        assertFalse(matches(filter, movie(5, "Yılsız", "9")))
        assertEquals(2, filter.activeCount)
    }

    @Test
    fun `izlenenler yalniz istenince gizlenir`() {
        assertFalse(matches(CatalogFilter(hideSeen = true), movie(1, "A"), seen = setOf(1)))
        assertTrue(matches(CatalogFilter(hideSeen = true), movie(2, "B"), seen = setOf(1)))
        assertTrue(matches(CatalogFilter(), movie(1, "A"), seen = setOf(1)))
    }

    @Test
    fun `dizide tur ve cikis tarihi okunur`() {
        val reader = CatalogReader.series()
        val series = SeriesStream(seriesId = 5, name = "Dizi", genre = "Drama, Crime", releaseDate = "2021-01-01")
        assertTrue(CatalogFilter(genres = setOf("Suç"), years = setOf(YearSpan(2021))).matches(series, reader, emptySet()))
        assertFalse(CatalogFilter(genres = setOf("Komedi")).matches(series, reader, emptySet()))
    }

    @Test
    fun `yalniz listede bulunan degerler sunulur`() {
        val options = CatalogFilterOptions.of(listOf(movie(1, "A (2020)", "7.2"), movie(2, "B")), CatalogReader.movies())
        assertEquals(listOf(YearSpan(2020)), options.years)
        assertEquals(listOf(6, 7), options.ratings)
        assertEquals(emptyList<String>(), options.genres)
    }

    @Test
    fun `eski yillar onar yil toplanir`() {
        val spans = CatalogFilterOptions.yearSpans((1985..2024).toList())
        assertEquals(listOf("2024", "2023", "2022", "2021", "2020", "2019", "2010'lar", "2000'ler", "1990'lar", "1980'ler"), spans.map { it.label })
        assertEquals(listOf("2001", "1950"), CatalogFilterOptions.yearSpans(listOf(1950, 2001, 1950)).map { it.label })
    }

    @Test
    fun `kapali suzgec konum anahtarini degistirmez, liste degisince suzgec sifirlanir`() {
        assertEquals("", CatalogFilter().positionSuffix)
        val store = CatalogFilterStore()
        store.movies.value = CatalogFilter(minRating = 8)
        store.series.value = CatalogFilter(hideSeen = true)
        store.clear()
        assertFalse(store.movies.value.isActive)
        assertFalse(store.series.value.isActive)
    }
}
