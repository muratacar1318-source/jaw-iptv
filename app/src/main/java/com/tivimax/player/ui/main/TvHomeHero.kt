package com.tivimax.player.ui.main

import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.VodDetailInfo
import com.tivimax.player.ui.vod.formatVodDuration

/** TV ana sayfası vitrininde gösterilen bilgi; odaktaki karta göre değişir. */
internal data class TvHomeHero(
    val key: String,
    val title: String,
    /** Tür: "Film", "Dizi", "Kaldığın yerden" ya da "Canlı". */
    val label: String,
    val year: String? = null,
    val rating: String? = null,
    /** Süre, tür, yayın saati gibi kısa bilgiler; ekranda aralarına nokta konur. */
    val details: List<String> = emptyList(),
    val description: String? = null,
    val progress: Float? = null,
    val progressText: String? = null,
    val backdropUrl: String? = null,
    val posterUrl: String? = null,
    val logoUrl: String? = null
)

/** [info] odaktaki filmin sonradan gelen bilgisidir; gelene kadar listedeki bilgiyle yetinilir. */
internal fun tvHomeHeroOf(content: SpotlightContent, info: VodDetailInfo? = null): TvHomeHero {
    val isMovie = content is SpotlightContent.Movie || content is SpotlightContent.Progress
    val genre = info?.genre?.firstGenre() ?: when (content) {
        is SpotlightContent.Series -> content.series.genre?.firstGenre()
        is SpotlightContent.EpisodeProgress -> content.series.genre?.firstGenre()
        else -> null
    }
    val duration = info?.let { formatVodDuration(it.duration, it.durationMinutes, it.durationSecs) }
    return TvHomeHero(
        key = content.key,
        title = content.title,
        label = content.eyebrow,
        year = content.year ?: info?.releaseDate?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) },
        rating = content.rating,
        details = listOfNotNull(duration, genre),
        description = content.description
            ?: info?.plot?.trim()?.takeIf { it.isNotEmpty() }
            ?: info?.description?.trim()?.takeIf { it.isNotEmpty() },
        progress = content.progressFraction,
        progressText = content.remainingText,
        backdropUrl = content.backdropUrlOrNull
            ?: info?.backdropPath?.takeIf { isMovie }?.firstOrNull { it.isNotBlank() },
        posterUrl = content.posterUrl
    )
}

/** Program bilgisi yoksa yalnız kanalın adı ve logosu görünür. */
internal fun tvHomeHeroOf(channel: LiveStream, epg: EpgProgram?, nowSec: Long): TvHomeHero {
    val hasTimes = epg != null && epg.startTimestamp > 0L && epg.stopTimestamp > epg.startTimestamp
    return TvHomeHero(
        key = "live_${channel.streamId}",
        title = channel.name,
        label = "Canlı",
        details = listOfNotNull(
            epg?.takeIf { hasTimes }?.getFormattedTime(),
            (epg?.getDecodedTitle() ?: channel.currentProgram)?.trim()?.takeIf { it.isNotEmpty() }
        ),
        description = epg?.getDecodedDescription()?.trim()?.takeIf { it.isNotEmpty() },
        progress = epgProgressAt(epg, nowSec),
        logoUrl = channel.streamIcon?.takeIf { it.isNotBlank() }
    )
}

private fun String.firstGenre(): String? = split(',', '/').firstOrNull { it.isNotBlank() }?.trim()
