package com.tivimax.player.ui.vm

import com.tivimax.player.data.model.EpisodeInfo
import com.tivimax.player.data.model.SeriesEpisode
import com.tivimax.player.data.model.SeriesInfoResponse
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.preferences.EpisodeRef
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.AdultFilter

/**
 * Sezon ve bölüm sırası. Bölüm verilen dizide yoksa sonuç null'dur: sezon numarasıyla tahmin edilirse
 * bellekte başka bir dizi varken onun bölümü açılır.
 */
object EpisodeOrder {
    fun next(episodes: Map<String, List<SeriesEpisode>>, episodeId: String): SeriesEpisode? {
        val keys = sortedKeys(episodes)
        val keyIndex = keyIndexOf(episodes, keys, episodeId)
        if (keyIndex < 0) return null
        val season = episodes[keys[keyIndex]].orEmpty()
        // Mevcut sezon bittiyse sıradaki boş olmayan sezonun 1. bölümüne geç (atlanan veya "01" biçimli sezonlar dahil)
        return season.getOrNull(season.indexOfFirst { it.id == episodeId } + 1)
            ?: keys.drop(keyIndex + 1).firstNotNullOfOrNull { episodes[it]?.firstOrNull() }
    }

    fun previous(episodes: Map<String, List<SeriesEpisode>>, episodeId: String): SeriesEpisode? {
        val keys = sortedKeys(episodes)
        val keyIndex = keyIndexOf(episodes, keys, episodeId)
        if (keyIndex < 0) return null
        val season = episodes[keys[keyIndex]].orEmpty()
        // Mevcut sezonun 1. bölümüyse bir önceki boş olmayan sezonun son bölümüne geç
        return season.getOrNull(season.indexOfFirst { it.id == episodeId } - 1)
            ?: keys.take(keyIndex).asReversed().firstNotNullOfOrNull { episodes[it]?.lastOrNull() }
    }

    private fun sortedKeys(episodes: Map<String, List<SeriesEpisode>>): List<String> =
        episodes.keys.sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }

    private fun keyIndexOf(episodes: Map<String, List<SeriesEpisode>>, keys: List<String>, episodeId: String): Int =
        keys.indexOfFirst { key -> episodes[key]?.any { it.id == episodeId } == true }
}

internal fun containsEpisode(info: SeriesInfoResponse?, episodeId: String): Boolean =
    info?.episodes?.values?.any { list -> list.any { it.id == episodeId } } == true

/** Dizi bilgisi alınamadığında bölümü oynatmaya yetecek kadar bilgi. */
internal fun EpisodeRef.toEpisode(): SeriesEpisode = SeriesEpisode(
    id = episodeId,
    episodeNum = episodeNum,
    title = title,
    containerExtension = ext,
    info = image?.let { EpisodeInfo(movieImage = it) },
    season = season
)

/**
 * Ana sayfadaki "Devam et" bölümleri: yarım kalmış, dizisi listede duran ve engelli kategoride olmayanlar.
 * Dizi başına yalnız en son izlenen bölüm döner. [refs] anahtarı ilerleme kaydının anahtarıyla aynıdır.
 */
internal fun continueEpisodes(
    progress: Map<String, WatchProgress>,
    refs: Map<String, EpisodeRef>,
    series: List<SeriesStream>,
    blocked: Set<String>
): List<Triple<WatchProgress, EpisodeRef, SeriesStream>> {
    val seriesById = AdultFilter.filterBlocked(series, blocked) { it.categoryId }.associateBy { it.seriesId }
    return refs.mapNotNull { (key, ref) ->
        val entry = progress[key]?.takeIf { it.positionMs > 10_000L && !it.isWatched } ?: return@mapNotNull null
        val owner = seriesById[ref.seriesId] ?: return@mapNotNull null
        Triple(entry, ref, owner)
    }
        .sortedByDescending { it.first.timestamp }
        .distinctBy { it.third.seriesId }
}

/**
 * "Devam et" kartındaki bölüm oynatılabilir mi? Kart dizi sayfasını atlayıp bölümü doğrudan açtığı için kilit
 * oynatmadan hemen önce tek tek sorulur. [filter] içerik süzgecidir: kategoriler okunmadıysa null'dır ve bölüm
 * açılmaz. [blockedNow] o anki kilit durumuyla hesaplanan engelli kategorilerdir: süzgeç akışı kilidin
 * kapanmasını bir an geriden izlese de kilitli dizi açılmaz.
 */
internal fun canResumeEpisode(series: SeriesStream, filter: Set<String>?, blockedNow: Set<String>): Boolean =
    filter != null && series.categoryId !in filter && series.categoryId !in blockedNow
