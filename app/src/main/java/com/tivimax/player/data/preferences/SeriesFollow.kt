package com.tivimax.player.data.preferences

import com.google.gson.annotations.SerializedName
import com.tivimax.player.data.model.SeriesEpisode

/**
 * Takip edilen bir dizinin bölüm kaydı. [count], [season] ve [episode] kullanıcının bildiği son durumdur; latest ile
 * başlayanlar sunucuda son görülendir. JSON adları sabittir; eksik alan varsayılanıyla okunur.
 */
data class SeriesFollowEntry(
    @SerializedName("count") val count: Int = 0,
    @SerializedName("season") val season: Int = 0,
    @SerializedName("episode") val episode: Int = 0,
    @SerializedName("latestCount") val latestCount: Int = 0,
    @SerializedName("latestSeason") val latestSeason: Int = 0,
    @SerializedName("latestEpisode") val latestEpisode: Int = 0,
    @SerializedName("newCount") val newCount: Int = 0,
    @SerializedName("foundAt") val foundAt: Long = 0L,
    @SerializedName("lastModified") val lastModified: String? = null,
    @SerializedName("checkedAt") val checkedAt: Long = 0L
) {
    /** Karşılaştırılacak ilk durum yazıldı mı? Yazılmadan hiçbir bölüm yeni sayılmaz. */
    val hasBaseline: Boolean get() = count > 0
}

/** Bölümün dizideki yeri. */
data class EpisodePosition(val season: Int, val episode: Int) : Comparable<EpisodePosition> {
    override fun compareTo(other: EpisodePosition): Int = compareValuesBy(this, other, { it.season }, { it.episode })
}

/** Takip edilen dizilerde yeni bölümü bulan kurallar. */
object SeriesFollow {
    const val MAX_ENTRIES = 200

    /** Liste güncellemesi başına bölümleri sorulan en fazla dizi; sunucu yorulmasın. */
    const val MAX_CHECKS = 15

    /** Son izlenenler önde, favoriler arkada. */
    fun followedIds(favorites: Set<String>, refs: Map<String, EpisodeRef>): List<Int> {
        val watched = refs.values.sortedByDescending { it.savedAt }.map { it.seriesId }
        return (watched + favorites.mapNotNull { it.toIntOrNull() }).filter { it != 0 }.distinct().take(MAX_ENTRIES)
    }

    /**
     * Bölümleri sorulacak diziler. [modified]: listedeki dizilerin değişme zamanı. En uzun süredir bakılmayan önce gelir;
     * her güncellemede bütün zamanları değiştiren sunucuda sıra böylece her diziye gelir.
     */
    fun toCheck(followed: List<Int>, entries: Map<Int, SeriesFollowEntry>, modified: Map<Int, String>): List<Int> =
        followed
            .filter { id -> modified[id]?.let { isChanged(entries[id], it) } == true }
            .sortedBy { entries[it]?.checkedAt ?: 0L }
            .take(MAX_CHECKS)

    private fun isChanged(entry: SeriesFollowEntry?, modified: String): Boolean {
        val known = entry?.lastModified
        // Zamanı bilinmeyen dizi değişmiş olabilir
        if (entry == null || !entry.hasBaseline || known.isNullOrBlank() || modified.isBlank()) return true
        val before = known.toLongOrNull()
        val after = modified.toLongOrNull()
        return if (before != null && after != null) after > before else known != modified
    }

    /** Bölümlerin yerleri; aynı bölümün ikinci kopyası (başka kalite) sayılmaz. */
    fun positionsOf(episodes: Map<String, List<SeriesEpisode>>?): List<EpisodePosition> =
        episodes.orEmpty()
            .flatMap { (key, list) -> list.map { (key.toIntOrNull() ?: it.season) to it } }
            .distinctBy { (season, episode) -> if (episode.episodeNum > 0) "$season:${episode.episodeNum}" else "id:${episode.id}" }
            .map { (season, episode) -> EpisodePosition(season, episode.episodeNum.coerceAtLeast(0)) }

    /** Sunucudan gelen bölümlerle kaydı günceller; [current] boşsa (yanıt yok ya da bölümsüz) yalnız sıra ilerler. */
    fun afterCheck(
        old: SeriesFollowEntry?,
        current: List<EpisodePosition>,
        modified: String,
        nowMs: Long
    ): SeriesFollowEntry {
        val entry = old ?: SeriesFollowEntry()
        val last = current.maxOrNull() ?: return entry.copy(checkedAt = nowMs)
        val checked = entry.copy(lastModified = modified, checkedAt = nowMs)
        if (!entry.hasBaseline) return known(checked, current.size, last)

        val seen = EpisodePosition(entry.season, entry.episode)
        // Eksik gelen yanıt kaydı geriye almasın; bölümler dönünce hepsi yeni görünürdü
        if (last < seen) return checked

        val added = current.size - entry.count
        val fresh = when {
            // Bölüm numarası vermeyen sunucuda yalnız sayı bilinir
            last == seen && last.episode == 0 -> added
            // Son bölüm aynıysa araya eski bölüm konmuş ya da eskiler silinmiştir
            last == seen -> 0
            // Sayı artmadan son bölüm ilerlediyse bölümler yeniden numaralanmıştır
            else -> minOf(added, current.count { it > seen })
        }
        if (fresh <= 0) return known(checked, current.size, last)
        return checked.copy(
            latestCount = current.size,
            latestSeason = last.season,
            latestEpisode = last.episode,
            newCount = fresh,
            foundAt = if (fresh > entry.newCount) nowMs else entry.foundAt
        )
    }

    /** Kullanıcı diziyi açtı; [current] biliniyorsa yeni taban odur, bilinmiyorsa sunucuda son görülen. */
    fun afterOpen(old: SeriesFollowEntry?, current: List<EpisodePosition>, nowMs: Long): SeriesFollowEntry? {
        val last = current.maxOrNull()
        return when {
            last != null -> known((old ?: SeriesFollowEntry()).copy(checkedAt = nowMs), current.size, last)
            old == null || old.newCount == 0 -> old
            else -> known(old, old.latestCount, EpisodePosition(old.latestSeason, old.latestEpisode))
        }
    }

    private fun known(entry: SeriesFollowEntry, count: Int, last: EpisodePosition) = entry.copy(
        count = count,
        season = last.season,
        episode = last.episode,
        latestCount = count,
        latestSeason = last.season,
        latestEpisode = last.episode,
        newCount = 0
    )

    /** Sınır aşılırsa en uzun süredir bakılmayanlar atılır. */
    fun trimmed(entries: Map<Int, SeriesFollowEntry>): Map<Int, SeriesFollowEntry> =
        if (entries.size <= MAX_ENTRIES) entries
        else entries.entries.sortedByDescending { it.value.checkedAt }.take(MAX_ENTRIES).associate { it.key to it.value }
}
