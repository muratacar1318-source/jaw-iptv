package com.tivimax.player.ui.components

import java.util.Locale

/** Logosu olmayan kanalın kutusuna yazılan kısa ad: "TR: TRT 1 HD" -> "T1", "ATV" -> "ATV". */
internal object ChannelInitials {
    private val TR_LOCALE = Locale.forLanguageTag("tr-TR")

    /** Adın başındaki ülke kodu: "TR:", "|TR|", "[TR]", "TR - ". */
    private val COUNTRY_PREFIX = Regex("""^[^\p{L}\p{N}]*(?:\p{Lu}{2,3}\s*[:|\])]|\p{Lu}{2}\s+-\s)""")
    private val SEPARATORS = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val QUALITY_WORDS = setOf(
        "SD", "HD", "FHD", "UHD", "QHD", "4K", "8K", "HEVC", "H264", "H265", "RAW", "720P", "1080P", "50FPS", "60FPS"
    )

    /** Adda harf ya da rakam yoksa null. */
    fun of(name: String): String? {
        val words = wordsOf(name.replaceFirst(COUNTRY_PREFIX, "")).ifEmpty { wordsOf(name) }
        if (words.isEmpty()) return null
        val main = words.filterNot { it.uppercase(Locale.ROOT) in QUALITY_WORDS }.ifEmpty { words }
        val first = main[0]
        val second = main.getOrNull(1)
        val text = when {
            second == null -> if (first.length <= 4) first else first.firstChars(2)
            second.all { it.isDigit() } && second.length <= 3 -> first.firstChars(1) + second
            else -> first.firstChars(1) + second.firstChars(1)
        }
        return text.uppercase(TR_LOCALE)
    }

    private fun wordsOf(name: String): List<String> = name.split(SEPARATORS).filter { it.isNotEmpty() }

    /** Süslü harfler iki birimden oluşur; ortadan bölünürse bozuk karakter görünür. */
    private fun String.firstChars(count: Int): String =
        substring(0, offsetByCodePoints(0, count.coerceAtMost(codePointCount(0, length))))
}
