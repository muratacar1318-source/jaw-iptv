package com.tivimax.player.ui.live.modern

import java.util.Locale

/**
 * Türkçe karakter duyarsız arama yardımcı fonksiyonları.
 * 'İ'/'ı', 'Ş'/'ş', 'Ğ'/'ğ', 'Ü'/'ü', 'Ö'/'ö', 'Ç'/'ç' harflerini
 * hem Türkçe locale hem de diyatrikten arındırılmış biçimde karşılaştırır.
 */
object TurkishStringNormalizer {

    private val TR_LOCALE = Locale.forLanguageTag("tr-TR")

    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""
        return input.lowercase(TR_LOCALE)
            .replace('ı', 'i')
            .replace('ğ', 'g')
            .replace('ü', 'u')
            .replace('ş', 's')
            .replace('ö', 'o')
            .replace('ç', 'c')
            .replace('â', 'a')
            .replace('î', 'i')
            .replace('û', 'u')
            .trim()
    }

    /** [normalize] sonrası tek harfe inen her harfin veritabanında karşılaşılabilecek bütün yazılışları. */
    private val GLOB_CLASSES = mapOf(
        'a' to "aAâÂ",
        'c' to "cCçÇ",
        'g' to "gGğĞ",
        'i' to "iIıİîÎ",
        'o' to "oOöÖ",
        's' to "sSşŞ",
        'u' to "uUüÜûÛ"
    )

    /**
     * Veritabanı araması için SQLite GLOB deseni üretir ("çocuk" -> `*[cCçÇ][oOöÖ]...*`).
     * SQLite'ın LIKE'ı yalnız İngilizce harflerde büyük/küçük ayrımını yok sayar; "çocuk" yazınca
     * "Çocuk" ya da "ÇOCUK" bulunmaz. Bu desen [matches] ile aynı eşleşmeyi veritabanında verir.
     * Boş sorgu için boş dize döner.
     */
    fun toGlobPattern(query: String?): String {
        val clean = query?.trim().orEmpty()
        if (clean.isEmpty()) return ""
        val sb = StringBuilder(clean.length * 6 + 2).append('*')
        for (raw in clean) {
            when (raw) {
                '*' -> { sb.append("[*]"); continue }
                '?' -> { sb.append("[?]"); continue }
                '[' -> { sb.append("[[]"); continue }
            }
            val base = normalizeChar(raw)
            val known = GLOB_CLASSES[base]
            if (known != null) {
                sb.append('[').append(known).append(']')
                continue
            }
            val upper = base.uppercaseChar()
            if (base.isLetter() && upper != base) {
                sb.append('[').append(base).append(upper).append(']')
            } else {
                sb.append(raw)
            }
        }
        return sb.append('*').toString()
    }

    /** [toGlobPattern] deseninin "adı bununla başlayan" biçimi ("it" -> `[iI..][tT]*`). Boş sorgu için boş dize döner. */
    fun toGlobPrefixPattern(query: String?): String = toGlobPattern(query).drop(1)

    private fun normalizeChar(c: Char): Char = when (c) {
        'I', 'İ', 'ı', 'î', 'Î' -> 'i'
        'Ğ', 'ğ' -> 'g'
        'Ü', 'ü', 'û', 'Û' -> 'u'
        'Ş', 'ş' -> 's'
        'Ö', 'ö' -> 'o'
        'Ç', 'ç' -> 'c'
        'â', 'Â' -> 'a'
        else -> c.lowercaseChar()
    }

    /**
     * Hedef metin aranan sorguyu içeriyor mu?
     * Hem standart küçük harf hem de Türkçe normalize edilmiş haliyle kontrol eder.
     */
    fun matches(target: String?, query: String?): Boolean {
        if (query.isNullOrBlank()) return true
        if (target.isNullOrBlank()) return false

        val cleanQuery = query.trim()
        if (target.contains(cleanQuery, ignoreCase = true)) return true

        val targetLowerTr = target.lowercase(TR_LOCALE)
        val queryLowerTr = cleanQuery.lowercase(TR_LOCALE)
        if (targetLowerTr.contains(queryLowerTr)) return true

        val normTarget = normalize(target)
        val normQuery = normalize(cleanQuery)
        return normTarget.contains(normQuery)
    }
}
