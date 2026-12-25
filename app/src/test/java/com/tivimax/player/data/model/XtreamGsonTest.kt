package com.tivimax.player.data.model

import com.google.gson.stream.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.StringReader

class XtreamGsonTest {
    private val gson = createXtreamGson()

    private fun puan(json: String): Double? =
        gson.fromJson("""{"stream_id":1,"name":"A","rating_5based":$json}""", VodStream::class.java).rating5Based

    private fun afis(json: String): List<String>? =
        gson.fromJson("""{"series_id":1,"name":"A","backdrop_path":$json}""", SeriesStream::class.java).backdropPath

    private fun filmGorseli(json: String): List<String>? =
        gson.fromJson("""{"info":{"name":"A","backdrop_path":$json}}""", VodInfoResponse::class.java).info?.backdropPath

    @Test
    fun `film bilgisindeki yatay gorsel metin de liste de olabilir`() {
        assertEquals(listOf("a"), filmGorseli("""["a"]"""))
        assertEquals(listOf("a"), filmGorseli("\"a\""))
        assertEquals(emptyList<String>(), filmGorseli("\"\""))
        assertNull(filmGorseli("null"))
    }

    private fun dizi(json: String): SeriesInfoResponse = gson.fromJson(json, SeriesInfoResponse::class.java)

    @Test
    fun `puan bos ya da bozuksa null, sayi ve metin sayi okunur`() {
        assertNull(puan("\"\""))
        assertNull(puan("\"N/A\""))
        assertNull(puan("null"))
        assertEquals(4.5, puan("4.5")!!, 0.0001)
        assertEquals(4.5, puan("\"4.5\"")!!, 0.0001)
        assertEquals(4.5, puan("\"4,5\"")!!, 0.0001)
    }

    @Test
    fun `ilkel sayi alani bozuksa sifir olur`() {
        assertEquals(0, gson.fromJson("""{"num":"N/A","stream_id":"7","name":"A"}""", VodStream::class.java).num)
        assertEquals(7, gson.fromJson("""{"num":"","stream_id":"7","name":"A"}""", VodStream::class.java).streamId)
    }

    @Test
    fun `afis listesi metin olarak da okunur`() {
        assertEquals(listOf("a.jpg"), afis("\"a.jpg\""))
        assertEquals(emptyList<String>(), afis("\"\""))
        assertNull(afis("null"))
        assertEquals(listOf("a.jpg", "b.jpg"), afis("""["a.jpg","b.jpg"]"""))
        assertEquals(listOf("a.jpg"), afis("""[null,"a.jpg"]"""))
    }

    private fun kimlikler(json: String): List<Int> {
        val ids = mutableListOf<Int>()
        val reader = JsonReader(StringReader(json))
        reader.beginArray()
        while (reader.hasNext()) {
            gson.readRecord(reader, VodStream::class.java) { stream -> ids.add(stream.streamId) }
        }
        reader.endArray()
        return ids
    }

    @Test
    fun `uyumsuz kayittan sonraki saglam kayit atlanmaz`() {
        val json = """[{"stream_id":1,"name":"A"},{"stream_id":2,"name":{"x":1}},{"stream_id":3,"name":"C"},[],null,{"stream_id":4,"name":"D"}]"""
        assertEquals(listOf(1, 3, 4), kimlikler(json))
    }

    @Test
    fun `sozdizimi bozuksa hata cagirana cikar`() {
        try {
            kimlikler("""[{"stream_id":1,"name":"A"},{"stream_id" 2}]""")
            fail("Hata bekleniyordu")
        } catch (e: com.google.gson.JsonParseException) {
            assertNotNull(e)
        }
    }

    @Test
    fun `bos dizi gelen ayrinti nesneleri null olur`() {
        val r = dizi("""{"info":[],"episodes":{"1":[{"id":"10","title":"B1","season":1,"info":[]}]}}""")
        assertNull(r.info)
        assertEquals("10", r.episodes!!.getValue("1").single().id)
        assertNull(r.episodes!!.getValue("1").single().info)

        val film = gson.fromJson("""{"info":[],"movie_data":{"stream_id":5,"name":"F"}}""", VodInfoResponse::class.java)
        assertNull(film.info)
        assertEquals(5, film.movieData!!.streamId)
        val dolu = gson.fromJson("""{"info":{"name":"F","duration_secs":""}}""", VodInfoResponse::class.java)
        assertEquals("F", dolu.info!!.name)
        assertNull(dolu.info!!.durationSecs)
    }

    @Test
    fun `bolumler dizi icinde dizi gelirse sezona gore ayrilir`() {
        val r = dizi("""{"episodes":[[{"id":"1","season":3},{"id":"2","season":3}],[{"id":"9"}],[]]}""")
        assertEquals(listOf("3", "2"), r.episodes!!.keys.toList())
        assertEquals(listOf("1", "2"), r.episodes!!.getValue("3").map { it.id })
        assertEquals("9", r.episodes!!.getValue("2").single().id)
        assertTrue(dizi("""{"episodes":[]}""").episodes!!.isEmpty())
        assertNull(dizi("""{"episodes":""}""").episodes)
        assertNull(dizi("""{"episodes":null}""").episodes)
    }

    @Test
    fun `bolumde null ad ve uzanti varsayilan olur, kimliksiz bolum atlanir`() {
        val r = dizi("""{"episodes":{"1":[{"id":"1","title":null,"container_extension":null,"season":2},{"id":null,"title":"X"}]}}""")
        val bolum = r.episodes!!.getValue("1").single()
        assertEquals("1", bolum.id)
        assertEquals("", bolum.title)
        assertEquals("mp4", bolum.containerExtension)
        assertEquals(2, bolum.season)
    }

    @Test
    fun `bolum suresi bossa null, doluysa okunur`() {
        val r = dizi("""{"episodes":{"1":[{"id":"1","info":{"duration_secs":"","plot":"P"}},{"id":"2","info":{"duration_secs":"60"}}]}}""")
        val list = r.episodes!!.getValue("1")
        assertNull(list[0].info!!.durationSecs)
        assertEquals("P", list[0].info!!.plot)
        assertEquals(60L, list[1].info!!.durationSecs)
    }
}
