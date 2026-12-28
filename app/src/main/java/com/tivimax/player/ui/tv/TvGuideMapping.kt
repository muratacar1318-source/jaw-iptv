package com.tivimax.player.ui.tv

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.tivimax.player.data.epg.EpgWindow
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.decodeBase64IfNeeded
import com.tivimax.player.ui.AdultFilter
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.tv.guide.GuideBlock
import com.tivimax.player.ui.tv.guide.GuideProgram
import com.tivimax.player.ui.tv.guide.GuideTimeline
import com.tivimax.player.ui.tv.guide.TvChannelUi
import com.tivimax.player.ui.tv.guide.TvGroupUi
import com.tivimax.player.ui.tv.guide.TvProgramUi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val Turkish = Locale("tr", "TR")
private const val PLAYLIST_PREFIX = "playlist:"
private const val PARENTAL_ID = "parental"

/** Saat ve tarih metni her satırda gerekir; biçimleyici bir kez kurulur, saat dilimi değişirse yenilenir. */
private class DateText(private val pattern: String) {
    private val holder = ThreadLocal<SimpleDateFormat>()

    fun of(sec: Long): String {
        val zone = TimeZone.getDefault()
        val format = holder.get() ?: SimpleDateFormat(pattern, Turkish).also { holder.set(it) }
        if (format.timeZone != zone) format.timeZone = zone
        return format.format(Date(sec * 1000L))
    }
}

private val HourFormat = DateText("HH:mm")
private val DateTimeFormat = DateText("d MMM EEE HH:mm")
private val DayKeyFormat = DateText("yyyyMMdd")
private val LongDayFormat = DateText("d MMMM EEEE")

internal fun hourText(sec: Long): String = HourFormat.of(sec)

internal fun dateTimeText(sec: Long): String = DateTimeFormat.of(sec)

internal fun dayText(sec: Long, nowSec: Long): String = when (DayKeyFormat.of(sec)) {
    DayKeyFormat.of(nowSec) -> "Bugün"
    DayKeyFormat.of(nowSec + 86_400L) -> "Yarın"
    DayKeyFormat.of(nowSec - 86_400L) -> "Dün"
    else -> LongDayFormat.of(sec)
}

internal fun LiveStream.toChannelUi(favoriteIds: Set<String>): TvChannelUi = TvChannelUi(
    id = streamId,
    number = num,
    name = name,
    logo = streamIcon,
    isFavorite = favoriteIds.isNotEmpty() && streamId.toString() in favoriteIds,
    hasArchive = tvArchive == 1 && directSource.isNullOrBlank()
)

/** Kanalın rehberde geriye gidilebilecek en eski anı; arşivi yoksa şimdiki zaman. */
internal fun LiveStream.oldestGuideSec(nowSec: Long): Long {
    val days = if (directSource.isNullOrBlank()) EpgWindow.archiveDays(tvArchive, tvArchiveDuration) else 0
    return nowSec - days * 86_400L
}

internal fun GuideBlock?.toProgramUi(nowSec: Long): TvProgramUi {
    val program = this?.program ?: return TvProgramUi(title = "Program bilgisi yok")
    val isCurrent = contains(nowSec)
    return TvProgramUi(
        title = program.title,
        timeText = if (program.isTimeKnown) "${hourText(program.startSec)} – ${hourText(program.endSec)}" else "",
        remainingText = if (isCurrent && program.isTimeKnown) GuideTimeline.remainingText(program.endSec, nowSec) else "",
        description = program.description,
        progress = if (program.isTimeKnown) GuideTimeline.progress(this, nowSec) else null
    )
}

/**
 * Kanalların rehber programlarını, kaynak listeler değişmedikçe yeniden çözmeden verir.
 * Hem ekrandaki satırlar hem kumanda aynı listeyi kullanır.
 */
internal class TvProgramSource(private val viewModel: MainViewModel) {
    private data class Entry(val key: List<Any?>, val programs: List<GuideProgram>)

    private val cache = HashMap<Int, Entry>()

    fun programs(channel: LiveStream, nowSec: Long): List<GuideProgram> {
        val upcoming = viewModel.epgProgramsMap.value[channel.streamId]
        val past = viewModel.pastProgramsMap.value[channel.streamId]
        val summary = viewModel.epgSummaryMap.value[channel.streamId]
        val reminders = viewModel.programReminders.value
        val key = listOf(
            System.identityHashCode(upcoming), System.identityHashCode(past),
            System.identityHashCode(summary), System.identityHashCode(reminders), nowSec / 300L
        )
        cache[channel.streamId]?.takeIf { it.key == key }?.let { return it.programs }

        val reminderKeys = reminders.mapTo(HashSet()) { it.key }
        val timed = (past.orEmpty() + upcoming.orEmpty() + listOfNotNull(summary))
            .filter { it.startTimestamp > 0L && it.stopTimestamp > it.startTimestamp }
            .distinctBy { it.startTimestamp }
            .map { it.toGuideProgram(channel, nowSec, reminderKeys) }
        val programs = if (timed.any { nowSec in it.startSec until it.endSec }) timed
        else timed + listOfNotNull(untimedCurrent(channel, summary, nowSec, timed))
        if (cache.size > 400) cache.clear()
        cache[channel.streamId] = Entry(key, programs)
        return programs
    }

    fun current(channel: LiveStream, nowSec: Long): GuideBlock? =
        programs(channel, nowSec)
            .firstOrNull { nowSec in it.startSec until it.endSec }
            ?.let { GuideBlock(it.startSec, it.endSec, it) }

    /** Rehberdeki programın uygulamadaki karşılığı (hatırlatma ve geri izleme için). */
    fun original(channel: LiveStream, program: GuideProgram): EpgProgram? =
        (viewModel.epgProgramsMap.value[channel.streamId].orEmpty() +
            viewModel.pastProgramsMap.value[channel.streamId].orEmpty())
            .firstOrNull { it.startTimestamp == program.startSec }

    private fun EpgProgram.toGuideProgram(channel: LiveStream, nowSec: Long, reminderKeys: Set<String>) = GuideProgram(
        startSec = startTimestamp,
        endSec = stopTimestamp,
        title = getDecodedTitle(),
        description = getDecodedDescription().trim(),
        hasArchive = stopTimestamp <= nowSec && viewModel.isCatchupAvailable(channel, this, nowSec * 1000L),
        hasReminder = "${channel.streamId}:${startTimestamp * 1000L}" in reminderKeys
    )

    /** Sunucu saat vermeden yalnız program adı gönderdiyse, adı bilinen saatlere uydurmadan gösterir. */
    private fun untimedCurrent(
        channel: LiveStream,
        summary: EpgProgram?,
        nowSec: Long,
        timed: List<GuideProgram>
    ): GuideProgram? {
        val title = summary?.takeIf { it.startTimestamp <= 0L }?.getDecodedTitle()
            ?: channel.currentProgram.decodeBase64IfNeeded().trim()
        if (title.isBlank()) return null
        val start = GuideTimeline.floorSlot(nowSec)
        val end = timed.filter { it.startSec > nowSec }.minOfOrNull { it.startSec } ?: (start + GuideTimeline.WINDOW_SEC)
        return GuideProgram(start, end, title, isTimeKnown = false)
    }
}

/** Grup sütununda görünen satırlar: son izlenenler, favoriler, kullanıcının grupları ve oynatma listesi. */
@Immutable
internal data class TvGroupList(
    val groups: List<TvGroupUi>,
    val playlistName: String,
    val playlistStartIndex: Int,
    val selectedIndex: Int
) {
    val selectedName: String get() = groups.getOrNull(selectedIndex)?.name.orEmpty()
}

internal fun TvGroupUi.isPlaylist(): Boolean = id.startsWith(PLAYLIST_PREFIX)
internal fun TvGroupUi.isParentalLock(): Boolean = id == PARENTAL_ID
internal fun TvGroupUi.playlistId(): String = id.removePrefix(PLAYLIST_PREFIX)
internal fun TvGroupUi.isChannelGroup(): Boolean = !isPlaylist() && !isParentalLock()

@Composable
internal fun rememberTvGroups(viewModel: MainViewModel): TvGroupList {
    val categories by viewModel.visibleLiveCategories.collectAsState()
    val ownGroups by viewModel.liveGroupCategories.collectAsState()
    val favorites by viewModel.favoriteLiveStreams.collectAsState()
    val recents by viewModel.recentChannels.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val activePlaylist by viewModel.activePlaylist.collectAsState()
    val selected by viewModel.selectedLiveCategory.collectAsState()
    val hasAdult by viewModel.hasAdultLiveCategory.collectAsState()
    val isUnlocked by viewModel.isParentalUnlocked.collectAsState()

    val groups = remember(categories, ownGroups, favorites.size, recents.size, playlists, activePlaylist, hasAdult, isUnlocked) {
        buildList {
            add(TvGroupUi("recents", "Son izlenenler", recents.size, Icons.Default.History))
            add(TvGroupUi("favorites", "Favoriler", favorites.size, Icons.Default.Star))
            ownGroups.forEach { add(TvGroupUi(it.categoryId, it.categoryName, it.itemCount, Icons.Default.Folder)) }
            // Kategoriler okunana dek seçili grup listede bulunsun; yoksa imleç Favoriler'e düşer
            if (categories.none { it.categoryId == "all" }) add(TvGroupUi("all", "Tüm kanallar", 0))
            categories.forEach { category ->
                val name = if (category.categoryId == "all") "Tüm kanallar" else category.categoryName
                add(TvGroupUi(category.categoryId, name, category.itemCount))
            }
            if (hasAdult) {
                val icon = if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock
                add(TvGroupUi(PARENTAL_ID, if (isUnlocked) "+18 açık" else "+18 kilitli", icon = icon))
            }
            playlists.filter { it.id != activePlaylist?.id }.forEach {
                add(TvGroupUi(PLAYLIST_PREFIX + it.id, it.name, icon = Icons.AutoMirrored.Filled.PlaylistPlay))
            }
        }.distinctBy { it.id }
    }
    return remember(groups, selected, activePlaylist?.name, ownGroups.size) {
        TvGroupList(
            groups = groups,
            playlistName = activePlaylist?.name ?: "Ana liste",
            playlistStartIndex = 2 + ownGroups.size,
            selectedIndex = groups.indexOfFirst { it.id == selected.ifBlank { "all" } }
        )
    }
}

/**
 * Seçili grubun kanalları; favoriler ve son izlenenler kendi listelerinden gelir.
 * [refreshKey] değişince sabit tutulan son izlenenler listesi yenilenir.
 */
@Composable
internal fun rememberTvChannels(viewModel: MainViewModel, refreshKey: Any? = null): List<LiveStream> {
    val selected by viewModel.selectedLiveCategory.collectAsState()
    val channels by viewModel.liveStreams.collectAsState()
    val favorites by viewModel.favoriteLiveStreams.collectAsState()
    val recents by viewModel.recentChannels.collectAsState()
    // İzledikçe sırası değişen geçmiş, grup açıkken sabit tutulur; satırlar ve kanal sırası kaymaz.
    // Kilit kapanınca geçmiş henüz yenilenmemiş olabilir; kopya güncel engelli kümeyle süzülür.
    val blockedIds by viewModel.blockedLiveCategoryIds.collectAsState()
    val recentsSnapshot = remember(selected, recents.isEmpty(), blockedIds, refreshKey) {
        AdultFilter.filterBlocked(recents, blockedIds) { it.categoryId }
    }
    // Sıra sabit kalırken geçmişten çıkarılan kanal listeden hemen düşer
    val recentIds = remember(recents) { recents.mapTo(HashSet()) { it.streamId } }
    val shownRecents = remember(recentsSnapshot, recentIds) { recentsSnapshot.filter { it.streamId in recentIds } }
    return when (selected) {
        "favorites" -> favorites
        "recents" -> shownRecents
        else -> channels
    }
}

internal fun selectTvGroup(viewModel: MainViewModel, groupId: String) {
    if (viewModel.liveSearchQuery.value.isNotEmpty()) viewModel.setLiveSearchQuery("")
    if (viewModel.selectedLiveCategory.value == groupId) return
    if (groupId == "favorites" || groupId == "recents") {
        viewModel.selectedLiveCategory.value = groupId
    } else {
        viewModel.loadLiveStreams(groupId)
    }
}
