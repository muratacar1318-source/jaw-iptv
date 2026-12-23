package com.tivimax.player.data.model

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.TypeAdapter
import com.google.gson.TypeAdapterFactory
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.lang.reflect.Type
import kotlinx.coroutines.CancellationException

/** Panel yanıtlarını okuyan Gson: boş ya da beklenmeyen türde gelen alan kaydı düşürmez. */
internal fun createXtreamGson(): Gson = GsonBuilder()
    .registerTypeAdapter(Int::class.javaPrimitiveType, LenientNumberAdapter<Int>(0) { it.toInt() })
    .registerTypeAdapter(Long::class.javaPrimitiveType, LenientNumberAdapter<Long>(0L) { it.toLong() })
    .registerTypeAdapter(Double::class.javaPrimitiveType, LenientNumberAdapter<Double>(0.0) { it })
    .registerTypeAdapter(Float::class.javaPrimitiveType, LenientNumberAdapter<Float>(0f) { it.toFloat() })
    // Boş olabilen (kutulu) alanlarda "değer yok" 0 değil null'dur
    .registerTypeAdapter(Int::class.javaObjectType, LenientNumberAdapter<Int>(null) { it.toInt() })
    .registerTypeAdapter(Long::class.javaObjectType, LenientNumberAdapter<Long>(null) { it.toLong() })
    .registerTypeAdapter(Double::class.javaObjectType, LenientNumberAdapter<Double>(null) { it })
    .registerTypeAdapter(Float::class.javaObjectType, LenientNumberAdapter<Float>(null) { it.toFloat() })
    .registerTypeAdapter(
        TypeToken.getParameterized(List::class.java, String::class.java).type,
        LenientStringListDeserializer()
    )
    .registerTypeAdapterFactory(EmptyObjectAsNullFactory())
    .create()

/**
 * Dizideki sıradaki kaydı okuyup [use]'a verir. Alanları uyumsuz kayıt atlanır ve okuyucu bir sonraki kayıtta kalır;
 * sözdizimi bozuksa hata çağırana çıkar.
 */
internal inline fun <T> Gson.readRecord(reader: JsonReader, type: Class<T>, use: (T) -> Unit) {
    val element = JsonParser.parseReader(reader)
    try {
        use(fromJson(element, type))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        // sessiz: bozuk kayıt atlanıyor; her kayıtta çalışan sıcak yol
    }
}

/** Sayı alanı için hoşgörülü okuyucu: boş, metin veya null değer [fallback] olur, kayıt atılmaz. */
internal class LenientNumberAdapter<T : Number>(
    private val fallback: T?,
    private val convert: (Double) -> T
) : TypeAdapter<T>() {
    override fun write(out: JsonWriter, value: T?) {
        if (value == null) out.nullValue() else out.value(value)
    }

    override fun read(reader: JsonReader): T? {
        val parsed = when (reader.peek()) {
            JsonToken.NUMBER, JsonToken.STRING -> reader.nextString().trim().replace(',', '.').toDoubleOrNull()
            JsonToken.BOOLEAN -> if (reader.nextBoolean()) 1.0 else 0.0
            JsonToken.NULL -> { reader.nextNull(); null }
            else -> { reader.skipValue(); null }
        }
        return if (parsed == null || parsed.isNaN()) fallback else convert(parsed)
    }
}

/** Metin listesi (ör. `backdrop_path`): düz metin gelirse tek öğeli liste, boş metin gelirse boş liste. */
internal class LenientStringListDeserializer : JsonDeserializer<List<String>> {
    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): List<String>? =
        when {
            json.isJsonPrimitive -> listOf(json.asString).filter { it.isNotBlank() }
            json.isJsonArray -> json.asJsonArray.filter { it.isJsonPrimitive }.map { it.asString }
            else -> null
        }
}

/** PHP panelleri boş nesneyi `[]` yazar: ayrıntı nesnelerinde nesne olmayan değer null sayılır. */
internal class EmptyObjectAsNullFactory : TypeAdapterFactory {
    override fun <T> create(gson: Gson, type: TypeToken<T>): TypeAdapter<T>? {
        val raw: Class<*> = type.rawType
        if (raw != VodDetailInfo::class.java && raw != VodStream::class.java &&
            raw != SeriesInfoDetail::class.java && raw != EpisodeInfo::class.java
        ) return null
        val delegate = gson.getDelegateAdapter(this, type)
        return object : TypeAdapter<T>() {
            override fun write(out: JsonWriter, value: T?) = delegate.write(out, value)

            override fun read(reader: JsonReader): T? {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    return null
                }
                return delegate.read(reader)
            }
        }
    }
}

/** Dizi bölümleri: `{"1":[…]}` ya da `[[…],[…]]`. İkincisinde anahtar bölümün sezonudur (yoksa sıra + 1). */
internal class EpisodesDeserializer : JsonDeserializer<Map<String, List<SeriesEpisode>>> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): Map<String, List<SeriesEpisode>>? = when {
        json.isJsonObject -> json.asJsonObject.entrySet().associate { (season, list) -> season to episodes(list, context) }
        json.isJsonArray -> {
            val bySeason = LinkedHashMap<String, List<SeriesEpisode>>()
            json.asJsonArray.forEachIndexed { index, list ->
                val items = episodes(list, context)
                if (items.isNotEmpty()) {
                    val key = (seasonOf(list) ?: (index + 1)).toString()
                    bySeason[key] = bySeason[key].orEmpty() + items
                }
            }
            bySeason
        }
        else -> null
    }

    private fun episodes(list: JsonElement, context: JsonDeserializationContext): List<SeriesEpisode> {
        if (!list.isJsonArray) return emptyList()
        return list.asJsonArray.filter { it.isJsonObject }
            .mapNotNull { context.deserialize<SeriesEpisode?>(it, SeriesEpisode::class.java) }
            .mapNotNull { cleaned(it) }
    }

    /** Gson açık null'u null olamaz alana yazar: kimliksiz bölüm atlanır, boş ad ve uzantı varsayılan olur. */
    private fun cleaned(e: SeriesEpisode): SeriesEpisode? {
        val id: String? = e.id
        val title: String? = e.title
        val extension: String? = e.containerExtension
        if (id == null) return null
        return SeriesEpisode(
            id = id,
            episodeNum = e.episodeNum,
            title = title ?: "",
            containerExtension = if (extension.isNullOrBlank()) "mp4" else extension,
            info = e.info,
            season = e.season
        )
    }

    /** Modelde `season` varsayılanı 1 olduğundan "alan yok" durumu ham veriden okunur. */
    private fun seasonOf(list: JsonElement): Int? = list.asJsonArray.filter { it.isJsonObject }.firstNotNullOfOrNull {
        val season = it.asJsonObject.get("season")
        if (season != null && season.isJsonPrimitive) season.asString.trim().toDoubleOrNull()?.toInt() else null
    }
}
