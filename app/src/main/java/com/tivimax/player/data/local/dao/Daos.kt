package com.tivimax.player.data.local.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.tivimax.player.data.local.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LiveDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<LiveCategoryEntity>)

    @Query("SELECT * FROM live_categories ORDER BY rowid ASC")
    fun getCategories(): Flow<List<LiveCategoryEntity>>

    @Query("SELECT * FROM live_categories ORDER BY rowid ASC")
    suspend fun getCategoriesList(): List<LiveCategoryEntity>

    @Query("DELETE FROM live_categories")
    suspend fun clearCategories()

    @Query("UPDATE live_categories SET itemCount = (SELECT COUNT(*) FROM live_streams WHERE live_streams.categoryId = live_categories.categoryId)")
    suspend fun updateAllCategoryItemCounts()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStreams(streams: List<LiveStreamEntity>)

    @Query("SELECT * FROM live_streams ORDER BY CASE WHEN num > 0 THEN 0 ELSE 1 END, num ASC, rowid ASC")
    fun getAllStreams(): Flow<List<LiveStreamEntity>>

    @Query("SELECT * FROM live_streams WHERE categoryId = :categoryId ORDER BY CASE WHEN num > 0 THEN 0 ELSE 1 END, num ASC, rowid ASC")
    fun getStreamsByCategory(categoryId: String): Flow<List<LiveStreamEntity>>

    // Sınır uygunluk sırasından sonra uygulanır: adı aramayla başlayan ve kısa olan önce gelir, birebir ad hep girer
    @Query("""
        SELECT * FROM live_streams
        WHERE name GLOB :query AND categoryId NOT IN (:excludedCategoryIds)
        ORDER BY CASE WHEN name GLOB :prefix THEN 0 ELSE 1 END, LENGTH(name) ASC, name ASC LIMIT 150
    """)
    fun searchStreams(query: String, prefix: String, excludedCategoryIds: List<String>): Flow<List<LiveStreamEntity>>

    @Query("SELECT * FROM live_streams WHERE categoryId = :categoryId AND name GLOB :query ORDER BY name ASC")
    fun searchStreamsInCategory(categoryId: String, query: String): Flow<List<LiveStreamEntity>>

    @Query("SELECT * FROM live_streams WHERE streamId = :streamId LIMIT 1")
    suspend fun getStreamById(streamId: Int): LiveStreamEntity?

    @Query("SELECT * FROM live_streams WHERE streamId IN (:ids) ORDER BY CASE WHEN num > 0 THEN 0 ELSE 1 END, num ASC, rowid ASC")
    fun getStreamsByIds(ids: List<Int>): Flow<List<LiveStreamEntity>>

    @Query("""
        SELECT * FROM live_streams 
        WHERE (:categoryId IS NULL OR categoryId = :categoryId)
        AND (:query = '' OR name GLOB :query)
        ORDER BY 
            CASE WHEN :sort = 'NAME_ASC' THEN name END COLLATE LOCALIZED ASC,
            CASE WHEN :sort = 'NAME_DESC' THEN name END COLLATE LOCALIZED DESC,
            CASE WHEN :sort = 'ADDED_DESC' THEN added END DESC,
            CASE WHEN num > 0 THEN 0 ELSE 1 END, num ASC, rowid ASC
    """)
    fun getStreamsFiltered(
        categoryId: String?,
        query: String = "",
        sort: String = "DEFAULT"
    ): Flow<List<LiveStreamEntity>>

    @Query("SELECT COUNT(*) FROM live_streams WHERE categoryId = :categoryId")
    suspend fun getStreamCountByCategory(categoryId: String): Int

    @Query("SELECT COUNT(*) FROM live_streams")
    suspend fun getTotalStreamCount(): Int

    // Kayıtlı kanal var mı: içerik sonradan gelince kategorisiz tür denetimi yeniden yapılır
    @Query("SELECT EXISTS(SELECT 1 FROM live_streams)")
    fun hasStreamsFlow(): Flow<Boolean>

    // Güncellemede değişmeyen satırlar yazılmasın diye karşılaştırılır; çağıran en çok 900 kimlik verir
    @Query("SELECT * FROM live_streams WHERE streamId IN (:ids)")
    suspend fun getStreamRows(ids: List<Int>): List<LiveStreamEntity>

    @Query("SELECT streamId FROM live_streams")
    suspend fun getAllStreamIds(): List<Int>

    // G-060: Toplu program rehberine yazılacak kanalların kimlikleri
    @Query("SELECT DISTINCT epgChannelId FROM live_streams WHERE epgChannelId IS NOT NULL AND epgChannelId != ''")
    suspend fun getDistinctEpgChannelIds(): List<String>

    // Geri izleme: arşivi olan kanalların rehber kimliği ve arşiv süresi (rehberin geçmiş penceresi buna göre)
    @Query("SELECT epgChannelId, tvArchive, tvArchiveDuration FROM live_streams WHERE tvArchive = 1 AND epgChannelId IS NOT NULL AND epgChannelId != ''")
    suspend fun getArchiveEpgChannels(): List<com.tivimax.player.data.epg.EpgWindow.ArchiveChannel>

    @Query("DELETE FROM live_streams WHERE streamId IN (:ids)")
    suspend fun deleteStreamsByIds(ids: List<Int>)

    @Query("SELECT categoryId FROM live_categories")
    suspend fun getAllCategoryIds(): List<String>

    @Query("DELETE FROM live_categories WHERE categoryId IN (:ids)")
    suspend fun deleteCategoriesByIds(ids: List<String>)

    @Query("DELETE FROM live_streams WHERE categoryId = :categoryId")
    suspend fun clearStreamsByCategory(categoryId: String)

    @Query("DELETE FROM live_streams")
    suspend fun clearAllStreams()

    // Paging 3 Desteği
    @Query("SELECT * FROM live_streams ORDER BY CASE WHEN num > 0 THEN 0 ELSE 1 END, num ASC, rowid ASC")
    fun getPagedAllStreams(): PagingSource<Int, LiveStreamEntity>

    @Query("SELECT * FROM live_streams WHERE categoryId = :categoryId ORDER BY CASE WHEN num > 0 THEN 0 ELSE 1 END, num ASC, rowid ASC")
    fun getPagedStreamsByCategory(categoryId: String): PagingSource<Int, LiveStreamEntity>

    @Query("SELECT * FROM live_streams WHERE name GLOB :query ORDER BY name ASC")
    fun getPagedSearchStreams(query: String): PagingSource<Int, LiveStreamEntity>
}

@Dao
interface VodDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<VodCategoryEntity>)

    @Query("SELECT * FROM vod_categories ORDER BY rowid ASC")
    fun getCategories(): Flow<List<VodCategoryEntity>>

    @Query("SELECT * FROM vod_categories ORDER BY rowid ASC")
    suspend fun getCategoriesList(): List<VodCategoryEntity>

    @Query("DELETE FROM vod_categories")
    suspend fun clearCategories()

    @Query("UPDATE vod_categories SET itemCount = (SELECT COUNT(*) FROM vod_streams WHERE vod_streams.categoryId = vod_categories.categoryId)")
    suspend fun updateAllCategoryItemCounts()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStreams(streams: List<VodStreamEntity>)

    @Query("SELECT * FROM vod_streams ORDER BY rowid ASC")
    fun getAllStreams(): Flow<List<VodStreamEntity>>

    @Query("SELECT * FROM vod_streams WHERE categoryId = :categoryId ORDER BY rowid ASC")
    fun getStreamsByCategory(categoryId: String): Flow<List<VodStreamEntity>>

    // Sıra kuralı LiveDao.searchStreams ile aynı
    @Query("""
        SELECT * FROM vod_streams
        WHERE name GLOB :query AND categoryId NOT IN (:excludedCategoryIds)
        ORDER BY CASE WHEN name GLOB :prefix THEN 0 ELSE 1 END, LENGTH(name) ASC, name ASC LIMIT 150
    """)
    fun searchStreams(query: String, prefix: String, excludedCategoryIds: List<String>): Flow<List<VodStreamEntity>>

    @Query("SELECT * FROM vod_streams ORDER BY CAST(COALESCE(NULLIF(added, ''), '0') AS INTEGER) DESC, rowid DESC LIMIT :limit")
    fun getRecentStreams(limit: Int = 20): Flow<List<VodStreamEntity>>

    @Query("SELECT * FROM vod_streams WHERE categoryId NOT IN (:excludedCategoryIds) ORDER BY CAST(COALESCE(NULLIF(added, ''), '0') AS INTEGER) DESC, rowid DESC LIMIT :limit")
    fun getRecentStreamsExcluding(excludedCategoryIds: List<String>, limit: Int = 20): Flow<List<VodStreamEntity>>

    @Query("SELECT * FROM vod_streams WHERE categoryId = :categoryId AND name GLOB :query ORDER BY name ASC")
    fun searchStreamsInCategory(categoryId: String, query: String): Flow<List<VodStreamEntity>>

    @Query("SELECT * FROM vod_streams WHERE streamId = :streamId LIMIT 1")
    suspend fun getStreamById(streamId: Int): VodStreamEntity?

    @Query("SELECT * FROM vod_streams WHERE streamId IN (:ids) ORDER BY name COLLATE LOCALIZED ASC")
    fun getStreamsByIds(ids: List<Int>): Flow<List<VodStreamEntity>>

    @Query("""
        SELECT * FROM vod_streams 
        WHERE (:categoryId IS NULL OR categoryId = :categoryId)
        AND (:query = '' OR name GLOB :query)
        ORDER BY 
            CASE WHEN :sort = 'NAME_ASC' THEN name END COLLATE LOCALIZED ASC,
            CASE WHEN :sort = 'NAME_DESC' THEN name END COLLATE LOCALIZED DESC,
            CASE WHEN :sort = 'RATING_DESC' THEN rating5Based END DESC,
            CASE WHEN :sort = 'ADDED_DESC' THEN added END DESC,
            rowid ASC
    """)
    fun getStreamsFiltered(
        categoryId: String?,
        query: String = "",
        sort: String = "DEFAULT"
    ): Flow<List<VodStreamEntity>>

    @Query("SELECT COUNT(*) FROM vod_streams WHERE categoryId = :categoryId")
    suspend fun getStreamCountByCategory(categoryId: String): Int

    @Query("SELECT COUNT(*) FROM vod_streams")
    suspend fun getTotalStreamCount(): Int

    // Kayıtlı film var mı: içerik sonradan gelince kategorisiz tür denetimi yeniden yapılır
    @Query("SELECT EXISTS(SELECT 1 FROM vod_streams)")
    fun hasStreamsFlow(): Flow<Boolean>

    // LiveDao.getStreamRows ile aynı
    @Query("SELECT * FROM vod_streams WHERE streamId IN (:ids)")
    suspend fun getStreamRows(ids: List<Int>): List<VodStreamEntity>

    @Query("SELECT streamId FROM vod_streams")
    suspend fun getAllStreamIds(): List<Int>

    @Query("DELETE FROM vod_streams WHERE streamId IN (:ids)")
    suspend fun deleteStreamsByIds(ids: List<Int>)

    @Query("SELECT categoryId FROM vod_categories")
    suspend fun getAllCategoryIds(): List<String>

    @Query("DELETE FROM vod_categories WHERE categoryId IN (:ids)")
    suspend fun deleteCategoriesByIds(ids: List<String>)

    @Query("DELETE FROM vod_streams WHERE categoryId = :categoryId")
    suspend fun clearStreamsByCategory(categoryId: String)

    @Query("DELETE FROM vod_streams")
    suspend fun clearAllStreams()

    // Paging 3 Desteği
    @Query("SELECT * FROM vod_streams ORDER BY rowid ASC")
    fun getPagedAllStreams(): PagingSource<Int, VodStreamEntity>

    @Query("SELECT * FROM vod_streams WHERE categoryId = :categoryId ORDER BY rowid ASC")
    fun getPagedStreamsByCategory(categoryId: String): PagingSource<Int, VodStreamEntity>

    @Query("SELECT * FROM vod_streams WHERE name GLOB :query ORDER BY name ASC")
    fun getPagedSearchStreams(query: String): PagingSource<Int, VodStreamEntity>
}

@Dao
interface SeriesDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<SeriesCategoryEntity>)

    @Query("SELECT * FROM series_categories ORDER BY rowid ASC")
    fun getCategories(): Flow<List<SeriesCategoryEntity>>

    @Query("SELECT * FROM series_categories ORDER BY rowid ASC")
    suspend fun getCategoriesList(): List<SeriesCategoryEntity>

    @Query("DELETE FROM series_categories")
    suspend fun clearCategories()

    @Query("UPDATE series_categories SET itemCount = (SELECT COUNT(*) FROM series_streams WHERE series_streams.categoryId = series_categories.categoryId)")
    suspend fun updateAllCategoryItemCounts()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStreams(streams: List<SeriesStreamEntity>)

    @Query("SELECT * FROM series_streams ORDER BY rowid ASC")
    fun getAllStreams(): Flow<List<SeriesStreamEntity>>

    @Query("SELECT * FROM series_streams WHERE categoryId = :categoryId ORDER BY rowid ASC")
    fun getStreamsByCategory(categoryId: String): Flow<List<SeriesStreamEntity>>

    // Sıra kuralı LiveDao.searchStreams ile aynı
    @Query("""
        SELECT * FROM series_streams
        WHERE name GLOB :query AND categoryId NOT IN (:excludedCategoryIds)
        ORDER BY CASE WHEN name GLOB :prefix THEN 0 ELSE 1 END, LENGTH(name) ASC, name ASC LIMIT 150
    """)
    fun searchStreams(query: String, prefix: String, excludedCategoryIds: List<String>): Flow<List<SeriesStreamEntity>>

    @Query("SELECT * FROM series_streams ORDER BY CAST(COALESCE(NULLIF(lastModified, ''), NULLIF(added, ''), '0') AS INTEGER) DESC, rowid DESC LIMIT :limit")
    fun getRecentStreams(limit: Int = 20): Flow<List<SeriesStreamEntity>>

    @Query("SELECT * FROM series_streams WHERE categoryId NOT IN (:excludedCategoryIds) ORDER BY CAST(COALESCE(NULLIF(lastModified, ''), NULLIF(added, ''), '0') AS INTEGER) DESC, rowid DESC LIMIT :limit")
    fun getRecentStreamsExcluding(excludedCategoryIds: List<String>, limit: Int = 20): Flow<List<SeriesStreamEntity>>

    @Query("SELECT * FROM series_streams WHERE categoryId = :categoryId AND name GLOB :query ORDER BY name ASC")
    fun searchStreamsInCategory(categoryId: String, query: String): Flow<List<SeriesStreamEntity>>

    @Query("SELECT * FROM series_streams WHERE seriesId = :seriesId LIMIT 1")
    suspend fun getStreamById(seriesId: Int): SeriesStreamEntity?

    @Query("SELECT * FROM series_streams WHERE seriesId IN (:ids) ORDER BY name COLLATE LOCALIZED ASC")
    fun getSeriesByIds(ids: List<Int>): Flow<List<SeriesStreamEntity>>

    @Query("""
        SELECT * FROM series_streams 
        WHERE (:categoryId IS NULL OR categoryId = :categoryId)
        AND (:query = '' OR name GLOB :query)
        ORDER BY 
            CASE WHEN :sort = 'NAME_ASC' THEN name END COLLATE LOCALIZED ASC,
            CASE WHEN :sort = 'NAME_DESC' THEN name END COLLATE LOCALIZED DESC,
            CASE WHEN :sort = 'RATING_DESC' THEN rating5Based END DESC,
            CASE WHEN :sort = 'ADDED_DESC' THEN lastModified END DESC,
            rowid ASC
    """)
    fun getStreamsFiltered(
        categoryId: String?,
        query: String = "",
        sort: String = "DEFAULT"
    ): Flow<List<SeriesStreamEntity>>

    @Query("SELECT COUNT(*) FROM series_streams WHERE categoryId = :categoryId")
    suspend fun getStreamCountByCategory(categoryId: String): Int

    @Query("SELECT COUNT(*) FROM series_streams")
    suspend fun getTotalStreamCount(): Int

    // Kayıtlı dizi var mı: içerik sonradan gelince kategorisiz tür denetimi yeniden yapılır
    @Query("SELECT EXISTS(SELECT 1 FROM series_streams)")
    fun hasStreamsFlow(): Flow<Boolean>

    // LiveDao.getStreamRows ile aynı
    @Query("SELECT * FROM series_streams WHERE seriesId IN (:ids)")
    suspend fun getSeriesRows(ids: List<Int>): List<SeriesStreamEntity>

    @Query("SELECT seriesId FROM series_streams")
    suspend fun getAllSeriesIds(): List<Int>

    @Query("DELETE FROM series_streams WHERE seriesId IN (:ids)")
    suspend fun deleteSeriesByIds(ids: List<Int>)

    @Query("SELECT categoryId FROM series_categories")
    suspend fun getAllCategoryIds(): List<String>

    @Query("DELETE FROM series_categories WHERE categoryId IN (:ids)")
    suspend fun deleteCategoriesByIds(ids: List<String>)

    @Query("DELETE FROM series_streams WHERE categoryId = :categoryId")
    suspend fun clearStreamsByCategory(categoryId: String)

    @Query("DELETE FROM series_streams")
    suspend fun clearAllStreams()

    // Paging 3 Desteği
    @Query("SELECT * FROM series_streams ORDER BY rowid ASC")
    fun getPagedAllStreams(): PagingSource<Int, SeriesStreamEntity>

    @Query("SELECT * FROM series_streams WHERE categoryId = :categoryId ORDER BY rowid ASC")
    fun getPagedStreamsByCategory(categoryId: String): PagingSource<Int, SeriesStreamEntity>

    @Query("SELECT * FROM series_streams WHERE name GLOB :query ORDER BY name ASC")
    fun getPagedSearchStreams(query: String): PagingSource<Int, SeriesStreamEntity>
}

/** G-060: Toplu program rehberi (XMLTV) tablosu. */
@Dao
interface EpgDao {
    @Insert
    suspend fun insertAll(programs: List<EpgProgramEntity>)

    /**
     * [ms]'den önce bitmiş programları siler. Arşivli kanalların geçmiş programları da tutulduğu için çağıran
     * `now - EpgWindow.MAX_PAST_MS` gibi en geniş geçmiş pencereyi vermelidir (6 saat verilirse geri izleme listesi boşalır).
     */
    @Query("DELETE FROM epg_programs WHERE endMs < :ms")
    suspend fun deleteOlderThan(ms: Long)

    @Query("DELETE FROM epg_programs")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM epg_programs")
    suspend fun count(): Int

    /** [fromMs, toMs] aralığıyla çakışan programlar, başlangıca göre sıralı. */
    @Query("SELECT * FROM epg_programs WHERE channelEpgId = :channelEpgId AND endMs > :fromMs AND startMs < :toMs ORDER BY startMs ASC")
    suspend fun programsFor(channelEpgId: String, fromMs: Long, toMs: Long): List<EpgProgramEntity>

    /**
     * Her kanal için şu an oynayan ve sonraki program (bitişi [nowMs]'den sonra olan ilk iki program).
     * Çok sayıda kimlik için çağıran 500'lük parçalara bölmelidir (SQLite değişken sınırı).
     */
    @Query(
        """
        SELECT p.* FROM epg_programs p
        WHERE p.channelEpgId IN (:channelEpgIds) AND p.endMs > :nowMs
          AND (SELECT COUNT(*) FROM epg_programs q
               WHERE q.channelEpgId = p.channelEpgId AND q.endMs > :nowMs AND q.startMs < p.startMs) < 2
        ORDER BY p.channelEpgId ASC, p.startMs ASC
        """
    )
    suspend fun nowAndNext(channelEpgIds: List<String>, nowMs: Long): List<EpgProgramEntity>

    /** Rehber var mı; rehber her yenilendiğinde yeniden yayınlanır. */
    @Query("SELECT EXISTS(SELECT 1 FROM epg_programs)")
    fun hasProgramsFlow(): Flow<Boolean>

    /** Adı [query] desenine uyan, bitmemiş programlar. Açıklama binlerce satırda taşınmasın diye [programsByIds] ile sonra okunur. */
    @Query("SELECT id, channelEpgId, startMs, title FROM epg_programs WHERE endMs > :nowMs AND title GLOB :query ORDER BY startMs ASC LIMIT :limit")
    suspend fun searchUpcoming(query: String, nowMs: Long, limit: Int): List<EpgProgramMatch>

    @Query("SELECT * FROM epg_programs WHERE id IN (:ids)")
    suspend fun programsByIds(ids: List<Long>): List<EpgProgramEntity>

    /** Şu an oynayan programlar. [earliestStartMs] kanalın bütün arşivinin taranmasını önler; çağıran en çok 500 kimlik verir. */
    @Query("SELECT * FROM epg_programs WHERE channelEpgId IN (:channelEpgIds) AND startMs > :earliestStartMs AND startMs <= :nowMs AND endMs > :nowMs")
    suspend fun playingNow(channelEpgIds: List<String>, earliestStartMs: Long, nowMs: Long): List<EpgProgramEntity>
}

/** Program aramasının hafif satırı. */
data class EpgProgramMatch(
    val id: Long,
    val channelEpgId: String,
    val startMs: Long,
    val title: String
)
