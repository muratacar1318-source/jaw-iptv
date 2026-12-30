package com.tivimax.player.ui.vm

import android.util.Log
import com.tivimax.player.data.model.SeriesInfoResponse
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.preferences.SeriesFollow
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.repository.XtreamRepository
import com.tivimax.player.ui.AdultFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Yeni bölümü gelen dizi; [season] ve [episode] en son bölümdür. */
data class NewEpisodeInfo(
    val series: SeriesStream,
    val season: Int,
    val episode: Int,
    val newCount: Int
) {
    val episodeLabel: String get() = if (episode > 0) "S$season B$episode" else "Sezon $season"
    val countLabel: String get() = "$newCount yeni bölüm"
}

/** Favori ve son izlenen dizilere gelen yeni bölümleri bulur; işaret dizi açılınca kalkar. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeriesFollowController(
    private val scope: CoroutineScope,
    private val repository: XtreamRepository,
    private val preferences: UserPreferences,
    private val seriesFilter: StateFlow<Set<String>?>
) {
    /** En son bulunan başta; kilitli ve gizli kategoriler süzülmüş. */
    val newEpisodeSeries: StateFlow<List<NewEpisodeInfo>> = combine(
        preferences.seriesFollowFlow, preferences.favoriteSeriesFlow, preferences.episodeRefsFlow
    ) { entries, favorites, refs ->
        // Takipten çıkan dizinin işareti sonraki güncelleme beklenmeden kalkar
        val followed = SeriesFollow.followedIds(favorites, refs).toHashSet()
        entries.filter { (id, entry) -> entry.newCount > 0 && id in followed }
    }
        .distinctUntilChanged()
        .flatMapLatest { marked ->
            if (marked.isEmpty()) return@flatMapLatest flowOf(emptyList<NewEpisodeInfo>())
            combine(repository.getSeriesStreamsByIdsFlow(marked.keys.toList()), seriesFilter) { rows, blocked ->
                if (blocked == null) return@combine emptyList<NewEpisodeInfo>()
                AdultFilter.filterBlocked(rows, blocked) { it.categoryId }
                    .sortedByDescending { marked[it.seriesId]?.foundAt ?: 0L }
                    .mapNotNull { series ->
                        marked[series.seriesId]?.let { NewEpisodeInfo(series, it.latestSeason, it.latestEpisode, it.newCount) }
                    }
            }
        }
        .restartOnDatabaseChange(repository.activeDbFlow) { e ->
            Log.w("SeriesFollow", "Yeni bölümler okunamadı (${e.javaClass.simpleName})")
            emptyList()
        }
        .flowOn(Dispatchers.Default)
        // Baştan hazır tutulur: detaydan dönünce işareti kalkmış dizi bir an görünüp odağı alıp götürmesin
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * Liste güncellemesi bittikten sonra çağrılır: değişen takipli dizilerin bölümlerini sırayla sorar. Hata dışarı
     * çıkmaz; liste ya da profil değişirse durur.
     */
    suspend fun checkAfterSync(playlistId: String) {
        try {
            withContext(Dispatchers.Default) { check(playlistId) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("SeriesFollow", "Yeni bölümlere bakılamadı (${e.javaClass.simpleName})")
        }
    }

    private suspend fun check(playlistId: String) {
        val profileId = preferences.getActiveProfileId()
        val followed = SeriesFollow.followedIds(preferences.favoriteSeriesFlow.first(), preferences.episodeRefsFlow.first())
        if (!isActive(playlistId, profileId) || followed.isEmpty()) return
        val modified = repository.database?.seriesDao()?.getSeriesRows(followed).orEmpty()
            .associate { it.seriesId to it.lastModified.orEmpty() }
        if (modified.isEmpty()) return

        val followedSet = followed.toHashSet()
        val entries = preferences.updateSeriesFollow(playlistId, profileId) { all -> all.filterKeys { it in followedSet } }
        var failures = 0
        SeriesFollow.toCheck(followed, entries, modified).forEachIndexed { index, seriesId ->
            if (index > 0) delay(REQUEST_GAP_MS)
            if (!isActive(playlistId, profileId)) return
            val result = repository.getSeriesInfo(seriesId)
            // İstek sürerken liste değiştiyse yanıt başka sunucudan gelmiş olabilir
            if (!isActive(playlistId, profileId)) return
            val current = SeriesFollow.positionsOf(result.getOrNull()?.episodes)
            preferences.updateSeriesFollow(playlistId, profileId) { all ->
                all + (seriesId to SeriesFollow.afterCheck(
                    all[seriesId], current, modified[seriesId].orEmpty(), System.currentTimeMillis()
                ))
            }
            failures = if (result.isFailure) failures + 1 else 0
            if (failures >= MAX_FAILURES) return
        }
    }

    private suspend fun isActive(playlistId: String, profileId: String): Boolean =
        preferences.getActivePlaylistId() == playlistId && preferences.getActiveProfileId() == profileId

    /** Dizi açıldı: işaret kalkar. [info] verilirse sonraki karşılaştırmanın tabanı ondaki bölümlerdir. */
    fun markSeen(seriesId: Int, info: SeriesInfoResponse? = null) {
        scope.launch(Dispatchers.Default) {
            val current = SeriesFollow.positionsOf(info?.episodes)
            preferences.updateSeriesFollow(preferences.getActivePlaylistId(), preferences.getActiveProfileId()) { all ->
                val entry = SeriesFollow.afterOpen(all[seriesId], current, System.currentTimeMillis())
                if (entry == null) all else all + (seriesId to entry)
            }
        }
    }

    private companion object {
        /** Bölüm istekleri arasındaki ara; açık yayın ve öteki istekler beklemesin. */
        const val REQUEST_GAP_MS = 1_500L

        /** Art arda bu kadar istek yanıtsız kalırsa sunucu yoğundur, sonraki güncelleme beklenir. */
        const val MAX_FAILURES = 3
    }
}
