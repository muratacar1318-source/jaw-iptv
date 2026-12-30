package com.tivimax.player.ui.vm

import android.util.Log
import com.tivimax.player.data.local.AppDatabase
import com.tivimax.player.data.local.entity.EpgProgramEntity
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.repository.XtreamRepository
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * Program rehberinden keşif: program arama ve "Şimdi yayında" rafı.
 * [allChannels] kilitli ve gizli kategorileri süzülmüş listedir; [contentFilter] null iken hiçbir şey gösterilmez.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProgramDiscoveryController(
    scope: CoroutineScope,
    private val repository: XtreamRepository,
    favorites: Flow<List<LiveStream>>,
    recents: Flow<List<LiveStream>>,
    private val allChannels: StateFlow<List<LiveStream>>,
    private val contentFilter: StateFlow<Set<String>?>
) {
    private class Guide(val db: AppDatabase, val hasPrograms: Boolean)

    private class OnNowInput(val db: AppDatabase, val sources: List<List<LiveStream>>)

    private class ChannelIndex(val channels: List<LiveStream>, val byEpgId: Map<String, List<LiveStream>>)

    @Volatile
    private var channelIndex: ChannelIndex? = null

    private val guide: Flow<Guide?> = repository.activeDbFlow.flatMapLatest { db ->
        if (db == null) flowOf(null) else db.epgDao().hasProgramsFlow().map { Guide(db, it) }
    }

    /** Listenin rehberi var mı; null: henüz bilinmiyor. */
    val hasGuide: StateFlow<Boolean?> = guide
        .map { it?.hasPrograms }
        .distinctUntilChanged()
        .restartOnDatabaseChange(repository.activeDbFlow) { e ->
            logFailure(e)
            null
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** Favorilerden, son izlenenlerden ve onların kategorilerinden şu an yayında olanlar; yalnız dinleyen varken tazelenir. */
    val onNow: StateFlow<List<OnNowItem>> =
        combine(guide, favorites, recents, allChannels, contentFilter) { guide, favorites, recents, all, blocked ->
            if (guide == null || !guide.hasPrograms || blocked == null) return@combine null
            val isAllowed = { channel: LiveStream -> channel.categoryId !in blocked }
            OnNowInput(
                guide.db,
                ProgramDiscovery.onNowSources(favorites.filter(isAllowed), recents.filter(isAllowed), all.filter(isAllowed))
            )
        }
            .flatMapLatest { input ->
                if (input == null) {
                    flowOf(emptyList<OnNowItem>())
                } else {
                    flow<List<OnNowItem>> {
                        // Açılışta kaynaklar art arda gelir; her biri için rehber okunmasın
                        delay(SETTLE_MS)
                        while (true) {
                            emit(loadOnNow(input))
                            delay(ON_NOW_REFRESH_MS)
                        }
                    }
                }
            }
            .restartOnDatabaseChange(repository.activeDbFlow) { e ->
                logFailure(e)
                emptyList()
            }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private suspend fun loadOnNow(input: OnNowInput): List<OnNowItem> {
        val now = System.currentTimeMillis()
        val epgIds = input.sources.flatten().map { ProgramDiscovery.epgIdOf(it) }.filter { it.isNotEmpty() }.distinct()
        val programs = HashMap<String, EpgProgramEntity>()
        for (chunk in epgIds.chunked(MAX_SQL_IDS)) {
            for (program in input.db.epgDao().playingNow(chunk, now - LONGEST_PROGRAM_MS, now)) {
                // Rehberde çakışan kayıt olursa en son başlayan geçerlidir
                val known = programs[program.channelEpgId]
                if (known == null || program.startMs > known.startMs) programs[program.channelEpgId] = program
            }
        }
        return ProgramDiscovery.pickOnNow(input.sources, programs)
    }

    /** Adı [query] içeren, bitmemiş programlar; başlangıca göre, en çok [ProgramDiscovery.MAX_RESULTS]. */
    suspend fun search(query: String): List<ProgramResult> = withContext(Dispatchers.Default) {
        val blocked = contentFilter.value ?: return@withContext emptyList()
        val dao = repository.database?.epgDao() ?: return@withContext emptyList()
        try {
            val matches = dao.searchUpcoming(
                TurkishStringNormalizer.toGlobPattern(query), System.currentTimeMillis(), MAX_MATCHES
            )
            if (matches.isEmpty()) return@withContext emptyList()
            val byEpgId = indexOf(allChannels.value).byEpgId
            val merged = ProgramDiscovery.merge(
                matches,
                channelsOf = { epgId -> byEpgId[epgId].orEmpty().filter { it.categoryId !in blocked } }
            )
            val programs = dao.programsByIds(merged.map { it.first.id }).associateBy { it.id }
            merged.mapNotNull { (match, channels) -> programs[match.id]?.let { ProgramResult(it, channels) } }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logFailure(e)
            emptyList()
        }
    }

    /** Her harfte on binlerce kanal yeniden dizilmesin; liste değişince yenilenir. */
    private fun indexOf(channels: List<LiveStream>): ChannelIndex =
        channelIndex?.takeIf { it.channels === channels }
            ?: ChannelIndex(channels, ProgramDiscovery.channelsByEpgId(channels)).also { channelIndex = it }

    private fun logFailure(e: Throwable) {
        Log.w("ProgramDiscovery", "Program rehberi okunamadı (${e.javaClass.simpleName})")
    }

    private companion object {
        const val ON_NOW_REFRESH_MS = 4L * 60_000L
        const val SETTLE_MS = 300L
        const val MAX_SQL_IDS = 500
        const val MAX_MATCHES = 3_000
        const val LONGEST_PROGRAM_MS = 24L * 3_600_000L
    }
}
