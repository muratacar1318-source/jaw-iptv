package com.tivimax.player.util

/** Yayın listesindeki ad: sondaki "(2026)" yılı addan ayrılmış hâli. */
data class MediaTitle(val name: String, val year: String?)

private val TRAILING_YEAR = Regex("""\s*[(\[]\s*((?:19|20)\d{2})\s*[)\]]\s*$""")

/**
 * Adın sonundaki parantezli yılı ayırır: "Baskı (2026)" -> "Baskı" + "2026".
 * Parantezsiz sayılara dokunulmaz; "Blade Runner 2049" ve "1917" adın kendisidir.
 */
fun splitMediaTitle(raw: String): MediaTitle {
    val match = TRAILING_YEAR.find(raw) ?: return MediaTitle(raw.trim(), null)
    val name = raw.substring(0, match.range.first).trim()
    return if (name.isEmpty()) MediaTitle(raw.trim(), null) else MediaTitle(name, match.groupValues[1])
}

/**
 * Bölüm adının başındaki tekrar eden numarayı atar: "Bölüm 3 - Karanlık" → "Karanlık".
 * Yalnız numaradan ibaretse ("Bölüm 3") boş döner; numara bölümle uyuşmuyorsa ada dokunulmaz.
 */
fun episodeNameOnly(title: String, episodeNum: Int): String {
    val m = EPISODE_PREFIX.find(title) ?: return title
    if (m.groupValues[1].toIntOrNull() != episodeNum) return title
    return title.substring(m.range.last + 1).trim()
}

private val EPISODE_PREFIX = Regex("^(?:Bölüm|BÖLÜM|bölüm|Episode|EPISODE)\\s*(\\d+)(?:\\s*[-–:.]\\s*|\\s*$)")
