package com.tivimax.player.data.backup

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Nedeni kullanıcıya aynen gösterilebilen yedek hatası. */
class BackupException(val userMessage: String) : Exception(userMessage)

/** Yedek dosyasının biçimi: ayar adı -> değer kayıtları, türleriyle birlikte. */
object BackupCodec {
    /** Yedek dosyası bundan büyük olamaz; yanlışlıkla seçilen büyük dosya belleği doldurmasın. */
    const val MAX_BYTES = 8 * 1024 * 1024

    private const val APP_ID = "jaw-iptv"
    private const val FORMAT = 1

    private const val NOT_A_BACKUP = "Bu dosya bir JAW IPTV yedeği değil."
    private const val TOO_BIG = "Bu dosya yedek olamayacak kadar büyük."
    internal const val DAMAGED = "Yedek dosyası bozuk ya da eksik."

    class Backup(val createdAtMs: Long, val values: Map<String, Any>)

    fun encode(values: Map<String, Any>, appVersion: String, createdAtMs: Long): String {
        val entries = JsonArray()
        for ((name, value) in values.toSortedMap()) {
            val entry = JsonObject()
            entry.addProperty("key", name)
            when (value) {
                is String -> entry.put("string", JsonPrimitive(value))
                is Int -> entry.put("int", JsonPrimitive(value))
                is Long -> entry.put("long", JsonPrimitive(value))
                is Boolean -> entry.put("bool", JsonPrimitive(value))
                is Float -> entry.put("float", JsonPrimitive(value))
                is Double -> entry.put("double", JsonPrimitive(value))
                is Set<*> -> {
                    entry.addProperty("type", "stringSet")
                    entry.add("value", JsonArray().apply { value.forEach { if (it is String) add(it) } })
                }
                else -> continue
            }
            entries.add(entry)
        }
        return JsonObject().apply {
            addProperty("app", APP_ID)
            addProperty("format", FORMAT)
            addProperty("appVersion", appVersion)
            addProperty("createdAt", createdAtMs)
            add("entries", entries)
        }.toString()
    }

    /** Yedek okunamıyorsa [BackupException] atar; tek tek bozuk ya da tanınmayan türdeki kayıtlar atlanır. */
    fun decode(text: String): Backup {
        if (text.length > MAX_BYTES) throw BackupException(TOO_BIG)
        val root = try {
            JsonParser.parseString(text.removePrefix("\uFEFF"))
        } catch (_: Exception) {
            throw BackupException(if (text.contains("\"$APP_ID\"")) DAMAGED else NOT_A_BACKUP)
        }
        if (!root.isJsonObject) throw BackupException(NOT_A_BACKUP)
        val file = root.asJsonObject
        if (file.primitive("app")?.asString != APP_ID) throw BackupException(NOT_A_BACKUP)
        val format = file.primitive("format")?.let { runCatching { it.asInt }.getOrNull() } ?: throw BackupException(DAMAGED)
        if (format > FORMAT) {
            throw BackupException("Bu yedek daha yeni bir sürümde alınmış. Önce uygulamayı güncelle.")
        }
        val entries = file.get("entries")?.takeIf { it.isJsonArray }?.asJsonArray ?: throw BackupException(DAMAGED)

        val values = LinkedHashMap<String, Any>()
        for (element in entries) {
            val entry = element.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val name = entry.primitive("key")?.takeIf { it.isString }?.asString ?: continue
            readValue(entry)?.let { values[name] = it }
        }
        val createdAt = file.primitive("createdAt")?.let { runCatching { it.asLong }.getOrNull() } ?: 0L
        return Backup(createdAt, values)
    }

    /** Dosyayı boyut sınırını aşmadan okur. */
    fun readText(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (out.size() + count > MAX_BYTES) throw BackupException(TOO_BIG)
            out.write(buffer, 0, count)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun readValue(entry: JsonObject): Any? {
        val value = entry.get("value") ?: return null
        val type = entry.primitive("type")?.asString
        if (type == "stringSet") {
            if (!value.isJsonArray) return null
            return value.asJsonArray.mapNotNullTo(LinkedHashSet<String>()) { item ->
                item.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            }
        }
        val single = value.takeIf { it.isJsonPrimitive }?.asJsonPrimitive ?: return null
        return try {
            when (type) {
                "string" -> if (single.isString) single.asString else null
                "bool" -> if (single.isBoolean) single.asBoolean else null
                "int" -> if (single.isNumber) single.asInt else null
                "long" -> if (single.isNumber) single.asLong else null
                "float" -> if (single.isNumber) single.asFloat else null
                "double" -> if (single.isNumber) single.asDouble else null
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun JsonObject.put(type: String, value: JsonPrimitive) {
        addProperty("type", type)
        add("value", value)
    }

    private fun JsonObject.primitive(name: String): JsonPrimitive? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
}
