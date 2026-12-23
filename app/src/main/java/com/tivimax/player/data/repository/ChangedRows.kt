package com.tivimax.player.data.repository

import com.tivimax.player.data.local.AppDatabase
import com.tivimax.player.data.local.entity.LiveStreamEntity
import com.tivimax.player.data.local.entity.SeriesStreamEntity
import com.tivimax.player.data.local.entity.VodStreamEntity

/** Tek sorguda okunan kimlik sayısı (SQLite değişken sınırı 999). */
private const val ID_CHUNK = 900

/**
 * Yazılması gereken kayıtlar: veritabanında olmayan ya da değişmiş olanlar. Aynı kimlik partide iki kez
 * geçiyorsa, yazma sırasında da olduğu gibi sonuncusu geçerlidir.
 */
internal fun <T> changedRows(
    incoming: List<T>,
    existing: Map<Int, T>,
    idOf: (T) -> Int,
    isSame: (old: T, new: T) -> Boolean = { old, new -> old == new }
): List<T> = incoming.associateBy(idOf).values.filter { row ->
    val old = existing[idOf(row)]
    old == null || !isSame(old, row)
}

private inline fun <T> readByIds(ids: List<Int>, idOf: (T) -> Int, read: (List<Int>) -> List<T>): Map<Int, T> {
    val result = HashMap<Int, T>(ids.size * 2)
    ids.chunked(ID_CHUNK).forEach { chunk -> read(chunk).forEach { result[idOf(it)] = it } }
    return result
}

internal suspend fun AppDatabase.writeChangedLive(rows: List<LiveStreamEntity>) {
    val existing = readByIds(rows.map { it.streamId }, { it.streamId }) { liveDao().getStreamRows(it) }
    val changed = changedRows(rows, existing, { it.streamId })
    if (changed.isNotEmpty()) liveDao().insertStreams(changed)
}

/**
 * Film ve dizide `num` yalnız panelin sıra numarasıdır: başa bir film eklenince hepsinde kayar ama ekranda ve sıralamada
 * kullanılmaz (sıra kimliğe göredir). Yalnız o değiştiyse kayıt yazılmaz. Kanalda ise numara görünür ve yazılır.
 */
internal fun sameVodRow(old: VodStreamEntity, new: VodStreamEntity): Boolean = old.copy(num = new.num) == new

internal fun sameSeriesRow(old: SeriesStreamEntity, new: SeriesStreamEntity): Boolean = old.copy(num = new.num) == new

internal suspend fun AppDatabase.writeChangedVod(rows: List<VodStreamEntity>) {
    val existing = readByIds(rows.map { it.streamId }, { it.streamId }) { vodDao().getStreamRows(it) }
    val changed = changedRows(rows, existing, { it.streamId }, ::sameVodRow)
    if (changed.isNotEmpty()) vodDao().insertStreams(changed)
}

internal suspend fun AppDatabase.writeChangedSeries(rows: List<SeriesStreamEntity>) {
    val existing = readByIds(rows.map { it.seriesId }, { it.seriesId }) { seriesDao().getSeriesRows(it) }
    val changed = changedRows(rows, existing, { it.seriesId }, ::sameSeriesRow)
    if (changed.isNotEmpty()) seriesDao().insertStreams(changed)
}
