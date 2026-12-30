package com.tivimax.player.data.preferences

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.playlist.PlaylistAutoUpdate
import com.tivimax.player.util.DeviceMode
import com.tivimax.player.util.OrientationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

// Dosya bozulursa her açılışta çökmek yerine boş tercihlerle devam edilir
val Context.appDataStore by preferencesDataStore(
    name = "tivimax_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

// JSON anahtarları sabittir (G-048): v1.5.1 ve öncesinde R8'in kısalttığı adlar (a..d) okurken kabul edilir.
data class WatchProgress(
    @SerializedName(value = "streamId", alternate = ["a"])
    val streamId: Int,
    @SerializedName(value = "positionMs", alternate = ["b"])
    val positionMs: Long,
    @SerializedName(value = "durationMs", alternate = ["c"])
    val durationMs: Long,
    @SerializedName(value = "timestamp", alternate = ["d"])
    val timestamp: Long = System.currentTimeMillis()
) {
    val isWatched: Boolean get() = durationMs > 0 && positionMs >= (durationMs * 0.88)
}

/**
 * G-081: Kullanıcının oluşturduğu kanal grubu ("Gruplarım"). [channelIds] kullanıcının belirlediği sırayla tutulur.
 * JSON anahtarları sabittir: {id, name, channelIds}.
 */
data class LiveChannelGroup(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("channelIds") val channelIds: List<String> = emptyList()
)

/** G-056: İzleme ilerlemesi kaydında tutulacak en fazla kayıt sayısı. */
const val MAX_WATCH_PROGRESS_ENTRIES = 500

/**
 * G-056: Kayıt sayısı [max]'ı aşarsa `timestamp`'ı en eski olanları atar. [keepKey] verilirse (az önce
 * eklenen kayıt) o hiçbir zaman atılmaz; zaman damgaları eşit olsa bile korunur.
 */
fun trimProgress(
    map: Map<String, WatchProgress>,
    max: Int = MAX_WATCH_PROGRESS_ENTRIES,
    keepKey: String? = null
): Map<String, WatchProgress> {
    if (map.size <= max) return map
    val kept = map.entries
        .sortedWith(
            compareByDescending<Map.Entry<String, WatchProgress>> { it.key == keepKey }
                .thenByDescending { it.value.timestamp }
        )
        .take(max)
    return kept.associate { it.key to it.value }
}

/**
 * Açılan bölümün hangi diziye ait olduğu. İlerleme kaydında yalnız bölüm kimliği var; ana sayfadaki
 * "Devam et" rafı diziyi buradan bulur. Bütün alanlar varsayılan değerli: eksik kayıt okunurken çökmez.
 */
data class EpisodeRef(
    @SerializedName("episodeId") val episodeId: String = "",
    @SerializedName("seriesId") val seriesId: Int = 0,
    @SerializedName("season") val season: Int = 1,
    @SerializedName("episodeNum") val episodeNum: Int = 0,
    @SerializedName("title") val title: String = "",
    @SerializedName("ext") val ext: String = "mp4",
    @SerializedName("image") val image: String? = null,
    @SerializedName("savedAt") val savedAt: Long = 0L
)

/** Bölüm bilgisi kaydında tutulacak en fazla kayıt sayısı. */
const val MAX_EPISODE_REFS = 100

/** [ref] kaydını ekler; sınır aşılırsa en eski kayıtlar atılır, yeni eklenen her zaman kalır. */
internal fun addEpisodeRef(
    map: Map<String, EpisodeRef>,
    key: String,
    ref: EpisodeRef,
    max: Int = MAX_EPISODE_REFS
): Map<String, EpisodeRef> {
    val older = (map - key).entries.sortedByDescending { it.value.savedAt }.take(max - 1)
    return older.associate { it.key to it.value } + (key to ref)
}

/** Bozuk kayıtta boş harita döner. */
internal fun parseEpisodeRefs(gson: Gson, json: String): Map<String, EpisodeRef> = try {
    val type = object : TypeToken<Map<String, EpisodeRef>>() {}.type
    gson.fromJson<Map<String, EpisodeRef>>(json, type) ?: emptyMap()
} catch (e: Exception) {
    logSilentFailure("Bölüm bilgisi verisi okunamadı", e)
    emptyMap()
}

/** Bozuk kayıtta boş harita döner; okunamayan satır atlanır. */
internal fun parseSeriesFollow(gson: Gson, json: String): Map<Int, SeriesFollowEntry> = try {
    val type = object : TypeToken<Map<String, SeriesFollowEntry?>>() {}.type
    val raw: Map<String, SeriesFollowEntry?>? = if (json.isBlank()) null else gson.fromJson(json, type)
    val entries = LinkedHashMap<Int, SeriesFollowEntry>()
    raw.orEmpty().forEach { (key, entry) ->
        val id = key.toIntOrNull()
        if (id != null && entry != null) entries[id] = entry
    }
    entries
} catch (e: Exception) {
    logSilentFailure("Dizi takibi verisi okunamadı", e)
    emptyMap()
}

class UserPreferences(private val context: Context) {

    private val gson = Gson()

    companion object {
        fun keyFor(base: String, playlistId: String): String {
            return if (playlistId == "default" || playlistId.isBlank()) {
                base
            } else {
                "${base}__${playlistId}"
            }
        }

        private const val SHRUNK_SYNC_PREFIX = "shrunk_sync__"

        /** Küçülen listenin ilk görülen sayısı (veritabanı ve içerik türü başına). */
        fun shrunkSyncKey(dbName: String, label: String): String = "$SHRUNK_SYNC_PREFIX${dbName}__$label"

        /** G-075: Aktif profil kimliği (küresel anahtar; ProfileRepository ile aynı). */
        val KEY_ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        private const val MAIN_PROFILE = "main"

        /**
         * G-075: Kişisel anahtar (favori, ilerleme, son kanallar, aramalar, sabitlenmiş kategoriler).
         * Ana profil eski anahtarları aynen kullanır, böylece taşıma gerekmez ve veri kaybolmaz.
         */
        fun personalKey(base: String, playlistId: String, profileId: String): String {
            val key = keyFor(base, playlistId)
            return if (profileId.isBlank() || profileId == MAIN_PROFILE) key else "${key}__p_${profileId}"
        }

        private const val SEEN_CATEGORIES_BASE = "seen_categories"
        private const val NEW_CATEGORIES_BASE = "new_categories"
        private const val CATEGORY_NAMES_BASE = "category_names_json"
        val KEY_HIDE_NEW_CATEGORIES = booleanPreferencesKey("hide_new_categories")

        private const val NEW_CONTENT_BASE = "new_content_json"
        val KEY_SHOW_NEW_CONTENT = booleanPreferencesKey("show_new_content")
        val KEY_SORT_CATEGORIES_BY_NAME = booleanPreferencesKey("sort_categories_by_name")

        private const val SERIES_FOLLOW_BASE = "series_follow_json"

        private const val REMINDERS_BASE = "program_reminders_json"

        /**
         * Bir tercih anahtarı hatırlatıcı kaydı mı. Liste verilirse yalnız o listenin (bütün profilleriyle),
         * profil verilirse yalnız o profilin, ikisi de verilmezse bütün hatırlatıcı kayıtları eşleşir.
         */
        fun isReminderKey(name: String, playlistId: String? = null, profileId: String? = null): Boolean {
            if (name != REMINDERS_BASE && !name.startsWith("${REMINDERS_BASE}__")) return false
            if (playlistId != null) {
                val target = keyFor(REMINDERS_BASE, playlistId)
                if (name != target && !name.startsWith("${target}__p_")) return false
            }
            if (profileId != null) {
                if (profileId.isBlank() || profileId == MAIN_PROFILE) return false
                if (!name.endsWith("__p_$profileId")) return false
            }
            return true
        }

        val KEY_ACTIVE_PLAYLIST_ID = stringPreferencesKey("active_playlist_id")

        val KEY_USERNAME = stringPreferencesKey("username")
        val KEY_PASSWORD = stringPreferencesKey("password")
        val KEY_SERVER_URL = stringPreferencesKey("server_url")
        val KEY_REMEMBER_ME = booleanPreferencesKey("remember_me")
        val KEY_IS_LOGGED_IN = booleanPreferencesKey("is_logged_in")
        val KEY_EXP_DATE = stringPreferencesKey("exp_date")
        val KEY_MAX_CONNECTIONS = stringPreferencesKey("max_connections")
        val KEY_ACTIVE_CONNECTIONS = stringPreferencesKey("active_connections")
        val KEY_STATUS = stringPreferencesKey("status")
        val KEY_IS_TRIAL = stringPreferencesKey("is_trial")
        val KEY_CREATED_AT = stringPreferencesKey("created_at")

        // Favoriler
        val KEY_FAVORITE_LIVE = stringSetPreferencesKey("fav_live")
        val KEY_FAVORITE_VOD = stringSetPreferencesKey("fav_vod")
        val KEY_FAVORITE_SERIES = stringSetPreferencesKey("fav_series")

        // İzleme Geçmişi ve Kaldığı Yer (JSON String)
        val KEY_WATCH_PROGRESS = stringPreferencesKey("watch_progress_json")

        // Ebeveyn Kilidi & Gizlenen Kategoriler
        val KEY_PARENTAL_PIN = stringPreferencesKey("parental_pin")
        val KEY_LOCKED_CATEGORIES = stringSetPreferencesKey("locked_categories")
        val KEY_PINNED_CATEGORIES = stringSetPreferencesKey("pinned_categories")

        // Son İzlenen Canlı Kanallar (Son 20 Kanal - JSON StreamId Listesi)
        val KEY_RECENT_LIVE_CHANNELS = stringPreferencesKey("recent_live_channels_json")

        // Son Aramalar (En fazla 8 - JSON Listesi)
        val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_searches_json")

        // Oynatıcı Tercihleri
        val KEY_ASPECT_RATIO = stringPreferencesKey("aspect_ratio") // "FIT", "FILL", "ZOOM", "16:9"
        val KEY_STREAM_FORMAT = stringPreferencesKey("stream_format") // "TS", "HLS"
        val KEY_FAST_ZAPPING = booleanPreferencesKey("fast_zapping") // true/false

        // Sıralama Tercihleri
        val KEY_LIVE_SORT = stringPreferencesKey("live_sort")
        val KEY_VOD_SORT = stringPreferencesKey("vod_sort")
        val KEY_SERIES_SORT = stringPreferencesKey("series_sort")

        // Canlı Yayın Senkronizasyonu (Düşük Gecikme)
        val KEY_AUTO_SYNC_LIVE = booleanPreferencesKey("auto_sync_live")

        // Resim İçinde Resim (PiP - Arka planda küçük pencere)
        val KEY_AUTO_PIP = booleanPreferencesKey("auto_pip")

        // Film ve Dizi Sürekli Tampon Süresi (Saniye - Varsayılan: 60s)
        val KEY_VOD_BUFFER_SECONDS = intPreferencesKey("vod_buffer_seconds")

        // Canlı Yayın Arabellek Boyutu (Saniye - 2, 5, 10)
        val KEY_LIVE_BUFFER_SECONDS = intPreferencesKey("live_buffer_seconds")

        // Görüntü kalitesi sınırı (satır sayısı: 1080, 720, 480; 0 = otomatik)
        val KEY_MAX_VIDEO_HEIGHT = intPreferencesKey("max_video_height")

        // Video Çözücü / Donanım Hızlandırma Modu ("HARDWARE", "SOFTWARE")
        val KEY_DECODER_MODE = stringPreferencesKey("decoder_mode")

        // Altyazı Tercihleri
        val KEY_SUBTITLE_SIZE = stringPreferencesKey("subtitle_size") // "KUCUK", "ORTA", "BUYUK", "COK_BUYUK"
        val KEY_SUBTITLE_COLOR = stringPreferencesKey("subtitle_color") // "BEYAZ", "SARI", "YESIL", "MAVI"
        val KEY_SUBTITLE_DELAY_MS = longPreferencesKey("subtitle_delay_ms") // 0..5000 ms

        // Varsayılan Ses ve Altyazı Dili Tercihleri
        val KEY_DEFAULT_AUDIO_LANG = stringPreferencesKey("default_audio_lang") // "tr", "en", "de", "fr", "auto"
        val KEY_DEFAULT_SUBTITLE_LANG = stringPreferencesKey("default_subtitle_lang") // "tr", "en", "de", "fr", "none", "auto"

        // Oynatıcı Motoru Tercihi ("EXOPLAYER", "VLC", "EXTERNAL_VLC")
        val KEY_PLAYER_ENGINE = stringPreferencesKey("player_engine")

        // Uygulama Teması (Görünüm)
        val KEY_APP_THEME = stringPreferencesKey("app_theme") // "MIDNIGHT", "OCEAN", "FOREST", "VIOLET"

        // Otomatik Kare Hızı Eşleme (Auto Frame Rate - AFR)
        val KEY_AUTO_FRAME_RATE = booleanPreferencesKey("auto_frame_rate") // true/false
        val KEY_LIGHT_MODE = booleanPreferencesKey("light_mode") // Hafif kip
        val KEY_TV_REMOTE_MAP = stringPreferencesKey("tv_remote_map") // Kumanda tuşlarının işleri (bkz. TvRemoteMap)

        val KEY_KEY_SOUND = stringPreferencesKey("key_sound") // Tuş sesi (bkz. KeySoundMode)
        val KEY_AUTO_NEXT_EPISODE = booleanPreferencesKey("auto_next_episode")
        val KEY_CONTROLS_TIMEOUT = stringPreferencesKey("controls_timeout") // bkz. ControlsTimeout

        // Açılışta Son İzlenen Kanalı Otomatik Başlatma
        val KEY_AUTO_START_LAST_CHANNEL = booleanPreferencesKey("auto_start_last_channel") // true/false
        val KEY_LAST_PLAYED_STREAM_ID = intPreferencesKey("last_played_stream_id")

        // Oynatma Listesi Senkronizasyon Durumu
        val KEY_IS_PLAYLIST_SYNCED = booleanPreferencesKey("is_playlist_synced")
        val KEY_LAST_SYNC_TIMESTAMP = stringPreferencesKey("last_sync_timestamp")

        // Cihaz Modu (PHONE, TABLET, TV)
        val KEY_DEVICE_MODE = stringPreferencesKey("device_mode")
        val KEY_DEVICE_MODE_SET = booleanPreferencesKey("device_mode_set")

        // Canlı TV Düzeni ("SHELF" = Raf Düzeni, "CLASSIC" = Klasik Düzen [Varsayılan])
        val KEY_LIVE_LAYOUT_MODE = stringPreferencesKey("live_layout_mode")
        const val LIVE_LAYOUT_SHELF = "SHELF"
        val KEY_TV_CATALOG_LAYOUT = stringPreferencesKey("tv_catalog_layout")
        const val TV_CATALOG_GROUPS = "GROUPS"
        const val TV_CATALOG_SHELVES = "SHELVES"
        const val LIVE_LAYOUT_CLASSIC = "CLASSIC"

        // Canlı TV Liste Görünüm Modu ("COMPACT" = Kompakt Liste, "GRID" = Izgara, "DETAILED" = Detaylı [Varsayılan])
        val KEY_LIVE_VIEW_MODE = stringPreferencesKey("live_view_mode")
        const val LIVE_VIEW_COMPACT = "COMPACT"
        const val LIVE_VIEW_GRID = "GRID"
        const val LIVE_VIEW_DETAILED = "DETAILED"

        // Dikey Kategori Navigasyon Modu ("CHIPS" = Yatay Çipler & Tam Genişlik [Varsayılan], "SIDEBAR" = Klasik Sol Panel, "DROPDOWN" = Kompakt Başlık Menüsü)
        val KEY_PORTRAIT_CATEGORY_NAV_STYLE = stringPreferencesKey("portrait_category_nav_style")
        const val PORTRAIT_CAT_NAV_CHIPS = "CHIPS"
        const val PORTRAIT_CAT_NAV_SIDEBAR = "SIDEBAR"
        const val PORTRAIT_CAT_NAV_DROPDOWN = "DROPDOWN"

        // Güncellemeyi Erteleme (Snooze)
        val KEY_SNOOZED_UPDATE_TAG = stringPreferencesKey("snoozed_update_tag")
        val KEY_SNOOZE_UPDATE_UNTIL = longPreferencesKey("snooze_update_until")

        // VOD Ön Isıtma Kalıcı Devre Dışı (Circuit Breaker)
        val KEY_VOD_PREWARM_DISABLED = booleanPreferencesKey("vod_prewarm_disabled")
    }

    val activePlaylistIdFlow: Flow<String> = context.appDataStore.data.map { prefs ->
        prefs[KEY_ACTIVE_PLAYLIST_ID] ?: "default"
    }.distinctUntilChanged() // Her ayar kaydında bu akışa bağlı akışlar baştan kurulmasın

    suspend fun getActivePlaylistId(): String = activePlaylistIdFlow.first()

    /** G-075: Aktif profil kimliği; kayıt yoksa ana profil. */
    val activeProfileIdFlow: Flow<String> = context.appDataStore.data
        .map { prefs -> prefs[KEY_ACTIVE_PROFILE_ID] ?: MAIN_PROFILE }
        .distinctUntilChanged()

    suspend fun getActiveProfileId(): String = activeProfileIdFlow.first()

    /** Kişisel akışlar (liste kimliği, profil kimliği) çifti üzerinden kurulur. */
    private val personalIdsFlow: Flow<Pair<String, String>> =
        combine(activePlaylistIdFlow, activeProfileIdFlow) { plId, profileId -> plId to profileId }.distinctUntilChanged()

    val usernameFlow: Flow<String> = context.appDataStore.data.map { it[KEY_USERNAME] ?: "" }
    val passwordFlow: Flow<String> = context.appDataStore.data.map { it[KEY_PASSWORD] ?: "" }
    val serverUrlFlow: Flow<String> = context.appDataStore.data.map { 
        val saved = it[KEY_SERVER_URL]
        if (saved.isNullOrBlank() || saved.contains("my-iptv-server")) {
            AppConfig.DEFAULT_SERVER_URL
        } else {
            saved
        }
    }
    val isLoggedInFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_IS_LOGGED_IN] ?: false }

    @OptIn(ExperimentalCoroutinesApi::class)
    val expDateFlow: Flow<String> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringPreferencesKey(keyFor("exp_date", id))] ?: "" }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val maxConnectionsFlow: Flow<String> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringPreferencesKey(keyFor("max_connections", id))] ?: "" }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeConnectionsFlow: Flow<String> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringPreferencesKey(keyFor("active_connections", id))] ?: "" }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val statusFlow: Flow<String> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringPreferencesKey(keyFor("status", id))] ?: "" }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val isTrialFlow: Flow<String> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringPreferencesKey(keyFor("is_trial", id))] ?: "" }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val createdAtFlow: Flow<String> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringPreferencesKey(keyFor("created_at", id))] ?: "" }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val favoriteLiveFlow: Flow<Set<String>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        context.appDataStore.data.map { it[stringSetPreferencesKey(personalKey("fav_live", id, pid))] ?: emptySet() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val favoriteVodFlow: Flow<Set<String>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        context.appDataStore.data.map { it[stringSetPreferencesKey(personalKey("fav_vod", id, pid))] ?: emptySet() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val favoriteSeriesFlow: Flow<Set<String>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        context.appDataStore.data.map { it[stringSetPreferencesKey(personalKey("fav_series", id, pid))] ?: emptySet() }
    }

    val parentalPinFlow: Flow<String> = context.appDataStore.data.map { it[KEY_PARENTAL_PIN] ?: "" } // boş = PIN henüz belirlenmemiş (G-050)
    val streamFormatFlow: Flow<String> = context.appDataStore.data.map { it[KEY_STREAM_FORMAT] ?: "TS" }
    val fastZappingFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_FAST_ZAPPING] ?: true }
    val aspectRatioFlow: Flow<String> = context.appDataStore.data.map { it[KEY_ASPECT_RATIO] ?: "FIT" }

    val liveSortFlow: Flow<String> = context.appDataStore.data.map { it[KEY_LIVE_SORT] ?: "DEFAULT" }
    val vodSortFlow: Flow<String> = context.appDataStore.data.map { it[KEY_VOD_SORT] ?: "DEFAULT" }
    val seriesSortFlow: Flow<String> = context.appDataStore.data.map { it[KEY_SERIES_SORT] ?: "DEFAULT" }
    val autoSyncLiveFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_AUTO_SYNC_LIVE] ?: true }
    /** G-060: "Program rehberini indir" anahtarı (varsayılan açık). */
    val epgDownloadEnabledFlow: Flow<Boolean> = context.appDataStore.data.map { it[booleanPreferencesKey("epg_download_enabled")] ?: true }
    /** "Listeyi otomatik güncelle" aralığı (saat); 0 = kapalı. */
    val playlistAutoUpdateHoursFlow: Flow<Int> = context.appDataStore.data.map {
        PlaylistAutoUpdate.normalize(it[intPreferencesKey("playlist_auto_update_hours")] ?: PlaylistAutoUpdate.DEFAULT_HOURS)
    }
    val autoPipFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_AUTO_PIP] ?: true }
    val vodBufferSecondsFlow: Flow<Int> = context.appDataStore.data.map { it[KEY_VOD_BUFFER_SECONDS] ?: 180 }
    val liveBufferSecondsFlow: Flow<Int> = context.appDataStore.data.map { it[KEY_LIVE_BUFFER_SECONDS] ?: 2 }
    val maxVideoHeightFlow: Flow<Int> = context.appDataStore.data.map { it[KEY_MAX_VIDEO_HEIGHT] ?: 0 }
    val decoderModeFlow: Flow<String> = context.appDataStore.data.map { it[KEY_DECODER_MODE] ?: "HARDWARE" }

    suspend fun setLiveSort(sort: String) {
        context.appDataStore.edit { it[KEY_LIVE_SORT] = sort }
    }

    suspend fun setVodSort(sort: String) {
        context.appDataStore.edit { it[KEY_VOD_SORT] = sort }
    }

    suspend fun setSeriesSort(sort: String) {
        context.appDataStore.edit { it[KEY_SERIES_SORT] = sort }
    }

    suspend fun setAutoSyncLive(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_AUTO_SYNC_LIVE] = enabled }
    }

    suspend fun setEpgDownloadEnabled(enabled: Boolean) {
        context.appDataStore.edit { it[booleanPreferencesKey("epg_download_enabled")] = enabled }
    }

    /** G-060: Aktif listenin toplu program rehberini son indirme zamanı (ms); hiç indirilmediyse 0. */
    suspend fun getEpgLastSyncMs(playlistId: String? = null): Long {
        val plId = playlistId ?: getActivePlaylistId()
        return context.appDataStore.data.first()[longPreferencesKey(keyFor("epg_last_sync", plId))] ?: 0L
    }

    suspend fun setEpgLastSyncMs(ms: Long, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        context.appDataStore.edit { it[longPreferencesKey(keyFor("epg_last_sync", plId))] = ms }
    }

    /** Toplu rehberin son başarısız indirme anı (ms); yoksa 0. */
    suspend fun getEpgLastFailureMs(playlistId: String): Long =
        context.appDataStore.data.first()[longPreferencesKey(keyFor("epg_last_failure", playlistId))] ?: 0L

    suspend fun setEpgLastFailureMs(ms: Long, playlistId: String) {
        context.appDataStore.edit { it[longPreferencesKey(keyFor("epg_last_failure", playlistId))] = ms }
    }

    suspend fun setPlaylistAutoUpdateHours(hours: Int) {
        context.appDataStore.edit { it[intPreferencesKey("playlist_auto_update_hours")] = hours }
    }

    /** Listenin baştan sona (kanal, film, dizi) son güncellendiği an (ms); bilinmiyorsa 0. */
    suspend fun getPlaylistFullSyncMs(playlistId: String): Long =
        context.appDataStore.data.first()[longPreferencesKey(keyFor("playlist_full_sync", playlistId))] ?: 0L

    suspend fun setPlaylistFullSyncMs(ms: Long, playlistId: String) {
        context.appDataStore.edit { it[longPreferencesKey(keyFor("playlist_full_sync", playlistId))] = ms }
    }

    suspend fun setAutoPip(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_AUTO_PIP] = enabled }
    }

    suspend fun setVodBufferSeconds(seconds: Int) {
        context.appDataStore.edit { it[KEY_VOD_BUFFER_SECONDS] = seconds }
    }

    suspend fun setLiveBufferSeconds(seconds: Int) {
        context.appDataStore.edit { it[KEY_LIVE_BUFFER_SECONDS] = seconds }
    }

    suspend fun setMaxVideoHeight(height: Int) {
        context.appDataStore.edit { it[KEY_MAX_VIDEO_HEIGHT] = height }
    }

    suspend fun setDecoderMode(mode: String) {
        context.appDataStore.edit { it[KEY_DECODER_MODE] = mode }
    }

    suspend fun setStreamFormat(format: String) {
        context.appDataStore.edit { it[KEY_STREAM_FORMAT] = format }
    }

    suspend fun setFastZapping(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_FAST_ZAPPING] = enabled }
    }

    suspend fun setServerUrl(url: String) {
        context.appDataStore.edit { it[KEY_SERVER_URL] = url }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val isPlaylistSyncedFlow: Flow<Boolean> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[booleanPreferencesKey(keyFor("is_playlist_synced", id))] ?: false }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val lastSyncTimestampFlow: Flow<String> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringPreferencesKey(keyFor("last_sync_timestamp", id))] ?: "" }
    }

    suspend fun setPlaylistSynced(synced: Boolean, timestamp: String = "", playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        context.appDataStore.edit { prefs ->
            prefs[booleanPreferencesKey(keyFor("is_playlist_synced", plId))] = synced
            if (timestamp.isNotEmpty()) {
                prefs[stringPreferencesKey(keyFor("last_sync_timestamp", plId))] = timestamp
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val watchProgressMapFlow: Flow<Map<String, WatchProgress>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        val key = stringPreferencesKey(personalKey("watch_progress_json", id, pid))
        context.appDataStore.data
            .map { prefs -> prefs[key] ?: "{}" }
            // G-056: Başka bir ayar (favori, tema, ses…) değişince JSON aynı kalır; yeniden ayrıştırma yapma.
            .distinctUntilChanged()
            .map { json ->
                val type = object : TypeToken<Map<String, WatchProgress>>() {}.type
                try {
                    gson.fromJson<Map<String, WatchProgress>>(json, type) ?: emptyMap()
                } catch (e: Exception) {
                    logSilentFailure("İzleme ilerlemesi verisi okunamadı", e)
                    emptyMap()
                }
            }
    }.flowOn(Dispatchers.Default)

    /** Açılan bölümlerin dizi bilgisi; anahtar [watchProgressMapFlow] anahtarıyla aynıdır. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val episodeRefsFlow: Flow<Map<String, EpisodeRef>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        val key = stringPreferencesKey(personalKey("episode_refs_json", id, pid))
        context.appDataStore.data
            .map { prefs -> prefs[key] ?: "{}" }
            .distinctUntilChanged()
            .map { json -> parseEpisodeRefs(gson, json) }
    }.flowOn(Dispatchers.Default)

    suspend fun saveCredentials(username: String, pass: String, serverUrl: String) {
        context.appDataStore.edit { prefs ->
            prefs[KEY_USERNAME] = username
            prefs[KEY_PASSWORD] = pass
            prefs[KEY_SERVER_URL] = serverUrl
            prefs[KEY_IS_LOGGED_IN] = true
        }
    }

    suspend fun saveAuth(
        username: String,
        password: String,
        serverUrl: String = AppConfig.DEFAULT_SERVER_URL,
        expDate: String = "",
        maxCons: String = "",
        activeCons: String = "",
        status: String = "",
        isTrial: String = "",
        createdAt: String = "",
        playlistId: String? = null
    ) {
        val plId = playlistId ?: getActivePlaylistId()
        context.appDataStore.edit { prefs ->
            prefs[KEY_USERNAME] = username
            prefs[KEY_PASSWORD] = password
            prefs[KEY_SERVER_URL] = serverUrl
            prefs[KEY_IS_LOGGED_IN] = true

            prefs[stringPreferencesKey(keyFor("exp_date", plId))] = expDate
            prefs[stringPreferencesKey(keyFor("max_connections", plId))] = maxCons
            prefs[stringPreferencesKey(keyFor("active_connections", plId))] = activeCons
            prefs[stringPreferencesKey(keyFor("status", plId))] = status
            prefs[stringPreferencesKey(keyFor("is_trial", plId))] = isTrial
            prefs[stringPreferencesKey(keyFor("created_at", plId))] = createdAt
        }
    }

    suspend fun logout(playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        context.appDataStore.edit { prefs ->
            prefs[KEY_IS_LOGGED_IN] = false
            prefs[KEY_PASSWORD] = ""
            prefs[KEY_IS_PLAYLIST_SYNCED] = false
            prefs[booleanPreferencesKey(keyFor("is_playlist_synced", plId))] = false
        }
    }

    suspend fun toggleFavoriteLive(streamId: String, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringSetPreferencesKey(personalKey("fav_live", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (current.contains(streamId)) {
                current.remove(streamId)
            } else {
                current.add(streamId)
            }
            prefs[key] = current
        }
    }

    suspend fun toggleFavoriteVod(streamId: String, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringSetPreferencesKey(personalKey("fav_vod", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (current.contains(streamId)) {
                current.remove(streamId)
            } else {
                current.add(streamId)
            }
            prefs[key] = current
        }
    }

    suspend fun toggleFavoriteSeries(seriesId: String, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringSetPreferencesKey(personalKey("fav_series", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (current.contains(seriesId)) {
                current.remove(seriesId)
            } else {
                current.add(seriesId)
            }
            prefs[key] = current
        }
    }

    suspend fun saveWatchProgress(streamId: Int, positionMs: Long, durationMs: Long, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("watch_progress_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val json = prefs[key] ?: "{}"
            val type = object : TypeToken<MutableMap<String, WatchProgress>>() {}.type
            val map: MutableMap<String, WatchProgress> = try {
                gson.fromJson(json, type) ?: mutableMapOf()
            } catch (e: Exception) {
                logSilentFailure("İzleme ilerlemesi verisi okunamadı", e)
                mutableMapOf()
            }
            val entryKey = streamId.toString()
            // Süresi bilinmeden gelen kayıt (oynatıcı hazır olmadan çıkış, TV'ye yansıtma) eldeki süreyi silmesin:
            // süre 0 olursa "izlendi" işareti ve ilerleme çubuğu kaybolur
            val knownDurationMs = if (durationMs > 0L) durationMs else map[entryKey]?.durationMs ?: 0L
            map[entryKey] = WatchProgress(streamId, positionMs, knownDurationMs)
            prefs[key] = gson.toJson(trimProgress(map, MAX_WATCH_PROGRESS_ENTRIES, keepKey = entryKey)) // G-056
        }
    }

    /** Bölüm açılırken bir kez yazılır; [streamId] ilerleme kaydındaki kimliktir. */
    suspend fun saveEpisodeRef(streamId: Int, ref: EpisodeRef, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("episode_refs_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val map = parseEpisodeRefs(gson, prefs[key] ?: "{}")
            prefs[key] = gson.toJson(addEpisodeRef(map, streamId.toString(), ref.copy(savedAt = System.currentTimeMillis())))
        }
    }

    suspend fun getWatchProgress(streamId: Int, playlistId: String? = null): WatchProgress? = withContext(Dispatchers.Default) {
        val plId = playlistId ?: getActivePlaylistId()
        val prefs = context.appDataStore.data.first()
        val key = stringPreferencesKey(personalKey("watch_progress_json", plId, getActiveProfileId()))
        val json = prefs[key] ?: return@withContext null
        val type = object : TypeToken<Map<String, WatchProgress>>() {}.type
        val map: Map<String, WatchProgress> = try {
            gson.fromJson(json, type) ?: emptyMap()
        } catch (e: Exception) {
            logSilentFailure("İzleme ilerlemesi verisi okunamadı", e)
            emptyMap()
        }
        map[streamId.toString()]
    }

    suspend fun removeWatchProgress(streamId: Int, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("watch_progress_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val json = prefs[key] ?: "{}"
            val type = object : TypeToken<MutableMap<String, WatchProgress>>() {}.type
            val map: MutableMap<String, WatchProgress> = try {
                gson.fromJson(json, type) ?: mutableMapOf()
            } catch (e: Exception) {
                logSilentFailure("İzleme ilerlemesi verisi okunamadı", e)
                mutableMapOf()
            }
            map.remove(streamId.toString())
            prefs[key] = gson.toJson(map)
        }
    }

    /**
     * G-080: Elle "izlendi" işareti. Konum = süre yazılır; süre bilinmiyorsa 1/1 yazılır ki isWatched true olsun.
     * Kayıt saveWatchProgress üzerinden gider, 500 kayıt sınırı aynen korunur.
     */
    suspend fun markWatched(id: Int, durationMs: Long, playlistId: String? = null) {
        val dur = if (durationMs > 0L) durationMs else 1L
        saveWatchProgress(id, dur, dur, playlistId)
    }

    /** G-080: "İzlenmedi yap" — ilerleme kaydını tamamen siler. */
    suspend fun clearWatched(id: Int, playlistId: String? = null) {
        removeWatchProgress(id, playlistId)
    }

    /** Bir sezonu tek seferde izlendi yapar (kimlik → süre); kayıt bölüm sayısı kadar değil bir kez yazılır. */
    suspend fun markWatchedAll(durationsById: Map<Int, Long>, playlistId: String? = null) = editWatchProgress(playlistId) { map ->
        durationsById.forEach { (id, durationMs) ->
            val duration = durationMs.coerceAtLeast(1L)
            map[id.toString()] = WatchProgress(id, duration, duration)
        }
        trimProgress(map, MAX_WATCH_PROGRESS_ENTRIES, keepKey = durationsById.keys.lastOrNull()?.toString().orEmpty())
    }

    suspend fun clearWatchedAll(ids: Collection<Int>, playlistId: String? = null) = editWatchProgress(playlistId) { map ->
        ids.forEach { map.remove(it.toString()) }
        map
    }

    private suspend fun editWatchProgress(
        playlistId: String?,
        change: (MutableMap<String, WatchProgress>) -> Map<String, WatchProgress>
    ) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("watch_progress_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val type = object : TypeToken<MutableMap<String, WatchProgress>>() {}.type
            val map: MutableMap<String, WatchProgress> = try {
                gson.fromJson(prefs[key] ?: "{}", type) ?: mutableMapOf()
            } catch (e: Exception) {
                logSilentFailure("İzleme ilerlemesi verisi okunamadı", e)
                mutableMapOf()
            }
            prefs[key] = gson.toJson(change(map))
        }
    }

    suspend fun clearAllWatchProgress(playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("watch_progress_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            prefs.remove(key)
        }
    }

    suspend fun setAspectRatio(ratio: String) {
        context.appDataStore.edit { it[KEY_ASPECT_RATIO] = ratio }
    }

    suspend fun getAspectRatio(): String {
        return context.appDataStore.data.first()[KEY_ASPECT_RATIO] ?: "FIT"
    }

    suspend fun setParentalPin(pin: String) {
        context.appDataStore.edit { it[KEY_PARENTAL_PIN] = pin }
    }

    suspend fun toggleCategoryHidden(categoryId: String, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringSetPreferencesKey(keyFor("locked_categories", plId))
        context.appDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (current.contains(categoryId)) current.remove(categoryId) else current.add(categoryId)
            prefs[key] = current
            prefs.unmarkNew(listOf(categoryId), plId)
        }
    }

    /** Yeni gelen kategoriler kendiliğinden gizlensin mi? */
    val hideNewCategoriesFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_HIDE_NEW_CATEGORIES] ?: false }

    suspend fun setHideNewCategories(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_HIDE_NEW_CATEGORIES] = enabled }
    }

    /**
     * Güncellemede gelen kategorileri görülmüş olarak kaydeder (ayar kapalıyken de). Ayar açıksa ilk kez gelenleri
     * gizler, "yeni geldi" diye işaretler ve gizlenenleri döner. Hepsi tek yazmadır; güncelleme yarıda kalsa da tutarlıdır.
     */
    suspend fun registerCategories(
        seen: Map<CategoryKind, Collection<String>>,
        existing: Map<CategoryKind, Collection<String>>,
        playlistId: String? = null
    ): Set<String> {
        val plId = playlistId ?: getActivePlaylistId()
        val record = stringSetPreferencesKey(keyFor(SEEN_CATEGORIES_BASE, plId))
        val locked = stringSetPreferencesKey(keyFor("locked_categories", plId))
        val fresh = stringSetPreferencesKey(keyFor(NEW_CATEGORIES_BASE, plId))
        var hidden = emptySet<String>()
        context.appDataStore.edit { prefs ->
            val update = SeenCategories.register(prefs[record].orEmpty(), seen, existing)
            prefs[record] = update.record
            hidden = if (prefs[KEY_HIDE_NEW_CATEGORIES] == true) update.added else emptySet()
            if (hidden.isNotEmpty()) {
                prefs[locked] = prefs[locked].orEmpty() + hidden
                prefs[fresh] = prefs[fresh].orEmpty() + hidden
            }
        }
        return hidden
    }

    /**
     * Listenin adresi ya da hesabı değişti: ilk gelecek kategoriler yeni sayılmaz. [isOtherProvider] ise eski
     * sağlayıcının kategorilerine verilen adlar, gizleme ve sabitleme de silinir; numaralar yeni sağlayıcıda başka
     * kategorilere aittir. (+18 kategoriler ada göre bulunur, bundan etkilenmez.)
     */
    suspend fun restartSeenCategories(playlistId: String, isOtherProvider: Boolean) {
        context.appDataStore.edit { prefs ->
            prefs[stringSetPreferencesKey(keyFor(SEEN_CATEGORIES_BASE, playlistId))] = SeenCategories.restarted
            prefs.remove(stringSetPreferencesKey(keyFor(NEW_CATEGORIES_BASE, playlistId)))
            if (isOtherProvider) {
                prefs.remove(stringPreferencesKey(keyFor(CATEGORY_NAMES_BASE, playlistId)))
                prefs.remove(stringSetPreferencesKey(keyFor("locked_categories", playlistId)))
                prefs.profileKeys("pinned_categories", playlistId).forEach { prefs.remove(stringSetPreferencesKey(it)) }
                // Dizi numaraları da başka dizilere aittir; eski bölüm sayılarıyla karşılaştırılmaz
                prefs.profileKeys(SERIES_FOLLOW_BASE, playlistId).forEach { prefs.remove(stringPreferencesKey(it)) }
            }
        }
    }

    /** Kendiliğinden gizlenmiş, kullanıcının daha görünür yapmadığı kategoriler. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val newCategoriesFlow: Flow<Set<String>> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringSetPreferencesKey(keyFor(NEW_CATEGORIES_BASE, id))] ?: emptySet() }
    }

    suspend fun unmarkNewCategories(categoryIds: Set<String>) {
        val plId = getActivePlaylistId()
        context.appDataStore.edit { it.unmarkNew(categoryIds, plId) }
    }

    private fun MutablePreferences.unmarkNew(categoryIds: Collection<String>, playlistId: String) {
        val key = stringSetPreferencesKey(keyFor(NEW_CATEGORIES_BASE, playlistId))
        this[key]?.let { this[key] = it - categoryIds.toSet() }
    }

    /** Kullanıcının verdiği kategori adları; anahtar [CategoryKind.nameKey]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val categoryNamesFlow: Flow<Map<String, String>> = activePlaylistIdFlow.flatMapLatest { id ->
        val key = stringPreferencesKey(keyFor(CATEGORY_NAMES_BASE, id))
        context.appDataStore.data.map { it[key].orEmpty() }.distinctUntilChanged().map { parseCategoryNames(it) }
    }

    /** [name] boşsa listedeki ada dönülür. */
    suspend fun setCategoryName(kind: CategoryKind, categoryId: String, name: String?) {
        val key = stringPreferencesKey(keyFor(CATEGORY_NAMES_BASE, getActivePlaylistId()))
        context.appDataStore.edit { prefs ->
            val names = parseCategoryNames(prefs[key].orEmpty())
            prefs[key] = gson.toJson(
                if (name.isNullOrBlank()) names - kind.nameKey(categoryId) else names + (kind.nameKey(categoryId) to name)
            )
        }
    }

    private fun parseCategoryNames(json: String): Map<String, String> = try {
        if (json.isBlank()) emptyMap()
        else gson.fromJson<Map<String, String>>(json, object : TypeToken<Map<String, String>>() {}.type) ?: emptyMap()
    } catch (e: Exception) {
        logSilentFailure("Kategori adları okunamadı", e)
        emptyMap()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val lockedCategoriesFlow: Flow<Set<String>> = activePlaylistIdFlow.flatMapLatest { id ->
        context.appDataStore.data.map { it[stringSetPreferencesKey(keyFor("locked_categories", id))] ?: emptySet() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val pinnedCategoriesFlow: Flow<Set<String>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        context.appDataStore.data.map { it[stringSetPreferencesKey(personalKey("pinned_categories", id, pid))] ?: emptySet() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val recentLiveChannelsFlow: Flow<String> = personalIdsFlow.flatMapLatest { (id, pid) ->
        context.appDataStore.data.map { it[stringPreferencesKey(personalKey("recent_live_channels_json", id, pid))] ?: "[]" }
    }

    // G-064: Program hatırlatıcıları (liste + profil başına, JSON)
    @OptIn(ExperimentalCoroutinesApi::class)
    val programRemindersJsonFlow: Flow<String> = personalIdsFlow.flatMapLatest { (id, pid) ->
        context.appDataStore.data.map { it[stringPreferencesKey(personalKey("program_reminders_json", id, pid))] ?: "[]" }
    }

    suspend fun saveProgramRemindersJson(json: String) {
        val key = stringPreferencesKey(personalKey("program_reminders_json", getActivePlaylistId(), getActiveProfileId()))
        context.appDataStore.edit { it[key] = json }
    }

    /**
     * Kayıtlı hatırlatıcılar: liste verilirse o listenin (bütün profilleriyle), profil verilirse o profilin,
     * ikisi de verilmezse bütün listelerin ve profillerin. Alarmlar listeden bağımsız olduğu için cihaz yeniden
     * açılınca hepsini yeniden kurmak ve liste/profil silinince alarmlarını kaldırmak için kullanılır.
     */
    suspend fun storedProgramReminders(
        playlistId: String? = null,
        profileId: String? = null
    ): List<com.tivimax.player.data.reminder.ProgramReminder> {
        val prefs = context.appDataStore.data.first()
        return prefs.asMap().entries
            .filter { isReminderKey(it.key.name, playlistId, profileId) }
            .flatMap { com.tivimax.player.data.reminder.ReminderRules.fromJson(it.value as? String) }
    }

    suspend fun saveRecentLiveChannels(streamIds: List<Int>, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("recent_live_channels_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            prefs[key] = gson.toJson(streamIds)
        }
    }

    /**
     * Açılan kanalı tek kayıtta hem "son kanal" yapar hem son izlenenlerin başına ekler; kayıttaki öteki
     * kanallar (kilitli olanlar dahil) korunur.
     */
    suspend fun recordPlayedLiveChannel(streamId: Int) {
        val plId = getActivePlaylistId()
        val profileId = getActiveProfileId()
        val key = stringPreferencesKey(personalKey("recent_live_channels_json", plId, profileId))
        val lastKey = intPreferencesKey(personalKey("last_played_stream_id", plId, profileId))
        context.appDataStore.edit { prefs ->
            val saved: List<Int> = try {
                gson.fromJson<List<Int>>(prefs[key] ?: "[]", object : TypeToken<List<Int>>() {}.type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
            prefs[key] = gson.toJson((listOf(streamId) + saved).distinct().take(20))
            prefs[lastKey] = streamId
        }
    }

    /** Kanalı son izlenenlerden çıkarır; kayıttaki öteki kanallar (kilitli olanlar dahil) korunur. */
    suspend fun removeRecentLiveChannel(streamId: Int) {
        val key = stringPreferencesKey(personalKey("recent_live_channels_json", getActivePlaylistId(), getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val saved = prefs[key] ?: return@edit
            prefs[key] = gson.toJson(parseNumberList(saved).filter { it != streamId })
        }
    }

    // ===== Yeni içerikler: güncellemede ilk kez görülen filmler ve diziler (liste başına) =====

    @OptIn(ExperimentalCoroutinesApi::class)
    val newContentFlow: Flow<NewContentRecord> = activePlaylistIdFlow.flatMapLatest { id ->
        val key = stringPreferencesKey(keyFor(NEW_CONTENT_BASE, id))
        context.appDataStore.data.map { it[key].orEmpty() }.distinctUntilChanged().map { parseNewContent(it) }
    }.flowOn(Dispatchers.Default)

    suspend fun updateNewContent(playlistId: String, change: (NewContentRecord) -> NewContentRecord) {
        val key = stringPreferencesKey(keyFor(NEW_CONTENT_BASE, playlistId))
        context.appDataStore.edit { prefs -> prefs[key] = gson.toJson(change(parseNewContent(prefs[key].orEmpty()))) }
    }

    private fun parseNewContent(json: String): NewContentRecord = try {
        if (json.isBlank()) NewContentRecord() else gson.fromJson(json, NewContentRecord::class.java) ?: NewContentRecord()
    } catch (e: Exception) {
        logSilentFailure("Yeni içerik verisi okunamadı", e)
        NewContentRecord()
    }

    // ===== Dizi takibi: dizi başına bilinen son bölüm (liste + profil başına) =====

    @OptIn(ExperimentalCoroutinesApi::class)
    val seriesFollowFlow: Flow<Map<Int, SeriesFollowEntry>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        val key = stringPreferencesKey(personalKey(SERIES_FOLLOW_BASE, id, pid))
        context.appDataStore.data.map { it[key].orEmpty() }.distinctUntilChanged().map { parseSeriesFollow(gson, it) }
    }.flowOn(Dispatchers.Default)

    /** Kaydı tek yazmada değiştirir ve yeni hâlini döner. */
    suspend fun updateSeriesFollow(
        playlistId: String,
        profileId: String,
        change: (Map<Int, SeriesFollowEntry>) -> Map<Int, SeriesFollowEntry>
    ): Map<Int, SeriesFollowEntry> {
        val key = stringPreferencesKey(personalKey(SERIES_FOLLOW_BASE, playlistId, profileId))
        var result = emptyMap<Int, SeriesFollowEntry>()
        context.appDataStore.edit { prefs ->
            val before = parseSeriesFollow(gson, prefs[key].orEmpty())
            result = SeriesFollow.trimmed(change(before))
            if (result != before) prefs[key] = gson.toJson(result)
        }
        return result
    }

    val showNewContentFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_SHOW_NEW_CONTENT] ?: true }

    suspend fun setShowNewContent(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_SHOW_NEW_CONTENT] = enabled }
    }

    /** Kategoriler ada göre mi sıralansın? Kapalıyken listenin kendi sırası kullanılır. */
    val sortCategoriesByNameFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_SORT_CATEGORIES_BY_NAME] ?: false }

    suspend fun setSortCategoriesByName(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_SORT_CATEGORIES_BY_NAME] = enabled }
    }

    suspend fun toggleCategoryPinned(categoryId: String, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringSetPreferencesKey(personalKey("pinned_categories", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (current.contains(categoryId)) {
                current.remove(categoryId)
            } else {
                current.add(categoryId)
            }
            prefs[key] = current
        }
    }

    // ===== G-081: Gruplarım (özel kanal grupları) ve favori kanal sırası — liste + profil başına =====

    @OptIn(ExperimentalCoroutinesApi::class)
    val liveChannelGroupsFlow: Flow<List<LiveChannelGroup>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        val key = stringPreferencesKey(personalKey("live_channel_groups_json", id, pid))
        context.appDataStore.data
            .map { prefs -> prefs[key] ?: "[]" }
            .distinctUntilChanged()
            .map { json -> parseLiveChannelGroups(json) }
    }.flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    val favoriteLiveOrderFlow: Flow<List<String>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        val key = stringPreferencesKey(personalKey("favorite_live_order_json", id, pid))
        context.appDataStore.data
            .map { prefs -> prefs[key] ?: "[]" }
            .distinctUntilChanged()
            .map { json -> parseIdList(json) }
    }.flowOn(Dispatchers.Default)

    /** Grupları tek seferde ve atomik olarak günceller ([transform] eski listeyi alır, yenisini döndürür). */
    suspend fun updateLiveChannelGroups(
        playlistId: String? = null,
        transform: (List<LiveChannelGroup>) -> List<LiveChannelGroup>
    ) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("live_channel_groups_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val current = parseLiveChannelGroups(prefs[key] ?: "[]")
            prefs[key] = gson.toJson(transform(current))
        }
    }

    suspend fun setFavoriteLiveOrder(ids: List<String>, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("favorite_live_order_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            prefs[key] = gson.toJson(ids)
        }
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun parseLiveChannelGroups(json: String): List<LiveChannelGroup> {
        return try {
            val type = object : TypeToken<List<LiveChannelGroup>>() {}.type
            val raw: List<LiveChannelGroup?> = gson.fromJson(json, type) ?: emptyList()
            // Gson eksik alanlara null koyabilir; burada temizlenir.
            raw.mapNotNull { g ->
                if (g == null || g.id == null || g.id.isBlank()) return@mapNotNull null
                LiveChannelGroup(
                    id = g.id,
                    name = if (g.name == null) "" else g.name,
                    channelIds = if (g.channelIds == null) emptyList() else g.channelIds.filterNotNull().distinct()
                )
            }
        } catch (e: Exception) {
            logSilentFailure("Kanal grupları okunamadı", e)
            emptyList()
        }
    }

    private fun parseIdList(json: String): List<String> {
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            val raw: List<String?> = gson.fromJson(json, type) ?: emptyList()
            raw.filterNotNull()
        } catch (e: Exception) {
            logSilentFailure("Favori sırası okunamadı", e)
            emptyList()
        }
    }

    // ===== G-081 sonu =====

    // ===== M3U listesinde kimliği değişen kayıtlar =====

    /** Bir kişisel kaydın, listenin bütün profillerindeki anahtar adları. */
    private fun Preferences.profileKeys(base: String, playlistId: String): List<String> {
        val target = keyFor(base, playlistId)
        return asMap().keys.map { it.name }.filter { it == target || it.startsWith("${target}__p_") }
    }

    private fun Preferences.textsIn(base: String, playlistId: String): List<String> =
        profileKeys(base, playlistId).mapNotNull { this[stringPreferencesKey(it)] }

    private fun parseNumberList(json: String): List<Int> = parseIdList(json).mapNotNull { it.toDoubleOrNull()?.toInt() }

    private fun parseProgress(json: String): Map<String, WatchProgress> = try {
        gson.fromJson<Map<String, WatchProgress>>(json, object : TypeToken<Map<String, WatchProgress>>() {}.type) ?: emptyMap()
    } catch (e: Exception) {
        logSilentFailure("İzleme ilerlemesi verisi okunamadı", e)
        emptyMap()
    }

    /** Bütün profillerin favori, grup, son izlenen ve hatırlatıcı kayıtlarındaki kanal kimlikleri. */
    suspend fun personalLiveIds(playlistId: String): List<Int> {
        val prefs = context.appDataStore.data.first()
        val ids = LinkedHashSet<Int>()
        prefs.profileKeys("fav_live", playlistId)
            .forEach { key -> prefs[stringSetPreferencesKey(key)]?.mapNotNullTo(ids) { it.toIntOrNull() } }
        prefs.textsIn("live_channel_groups_json", playlistId)
            .forEach { json -> parseLiveChannelGroups(json).forEach { g -> g.channelIds.mapNotNullTo(ids) { it.toIntOrNull() } } }
        prefs.textsIn("recent_live_channels_json", playlistId).forEach { ids.addAll(parseNumberList(it)) }
        prefs.profileKeys("last_played_stream_id", playlistId).forEach { key -> prefs[intPreferencesKey(key)]?.let { ids.add(it) } }
        storedProgramReminders(playlistId).mapTo(ids) { it.streamId }
        return ids.toList()
    }

    /** Bütün profillerin favori ve kaldığı yer kayıtlarındaki film kimlikleri. */
    suspend fun personalMovieIds(playlistId: String): List<Int> {
        val prefs = context.appDataStore.data.first()
        val ids = LinkedHashSet<Int>()
        prefs.profileKeys("fav_vod", playlistId)
            .forEach { key -> prefs[stringSetPreferencesKey(key)]?.mapNotNullTo(ids) { it.toIntOrNull() } }
        prefs.textsIn("watch_progress_json", playlistId)
            .forEach { json -> parseProgress(json).keys.mapNotNullTo(ids) { it.toIntOrNull() } }
        return ids.toList()
    }

    /** Kanal kimlikleri değişti ([moved]: eski -> yeni): bütün profillerin kayıtları ve hatırlatıcı alarmları taşınır. */
    suspend fun moveLiveIds(moved: Map<Int, Int>, playlistId: String) {
        val oldReminders = storedProgramReminders(playlistId)
        context.appDataStore.edit { prefs ->
            prefs.profileKeys("fav_live", playlistId).map { stringSetPreferencesKey(it) }.forEach { key ->
                prefs[key]?.let { prefs[key] = MovedIds.inTexts(it, moved).toSet() }
            }
            editTexts(prefs, "favorite_live_order_json", playlistId) { gson.toJson(MovedIds.inTexts(parseIdList(it), moved)) }
            editTexts(prefs, "live_channel_groups_json", playlistId) { gson.toJson(MovedIds.inGroups(parseLiveChannelGroups(it), moved)) }
            editTexts(prefs, "recent_live_channels_json", playlistId) { gson.toJson(MovedIds.inNumbers(parseNumberList(it), moved)) }
            prefs.profileKeys("last_played_stream_id", playlistId).map { intPreferencesKey(it) }.forEach { key ->
                prefs[key]?.let { moved[it] }?.let { prefs[key] = it }
            }
            editTexts(prefs, REMINDERS_BASE, playlistId) { json ->
                val reminders = com.tivimax.player.data.reminder.ReminderRules.fromJson(json)
                com.tivimax.player.data.reminder.ReminderRules.toJson(
                    reminders.map { it.copy(streamId = moved[it.streamId] ?: it.streamId) }.distinctBy { it.key }
                )
            }
        }
        if (oldReminders.none { it.streamId in moved }) return
        // Alarm eski kimliği taşır: kaldırılıp yeni kimlikle kurulur
        com.tivimax.player.data.reminder.ReminderScheduler.cancelRemoved(context, oldReminders, storedProgramReminders())
        com.tivimax.player.data.reminder.ReminderScheduler.scheduleAll(context, storedProgramReminders(playlistId))
    }

    /** Film kimlikleri değişti ([moved]: eski -> yeni): bütün profillerin favorileri ve kaldığı yerler taşınır. */
    suspend fun moveMovieIds(moved: Map<Int, Int>, playlistId: String) {
        context.appDataStore.edit { prefs ->
            prefs.profileKeys("fav_vod", playlistId).map { stringSetPreferencesKey(it) }.forEach { key ->
                prefs[key]?.let { prefs[key] = MovedIds.inTexts(it, moved).toSet() }
            }
            editTexts(prefs, "watch_progress_json", playlistId) { gson.toJson(MovedIds.inProgress(parseProgress(it), moved)) }
        }
    }

    private fun editTexts(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        base: String,
        playlistId: String,
        change: (String) -> String
    ) {
        prefs.profileKeys(base, playlistId).map { stringPreferencesKey(it) }.forEach { key ->
            prefs[key]?.let { prefs[key] = change(it) }
        }
    }

    /**
     * Film kategorisinin kimliği değişince ([renamed]: eski -> yeni) gizleme, sabitleme ve verilen adı yeni kimliğe de uygular.
     * Eski kimlik silinmez: aynı adlı kanal kategorisi onu kullanmayı sürdürür. Gizlenen yeni kimlikleri döner.
     */
    suspend fun copyCategoryChoices(renamed: Map<String, String>, playlistId: String): Set<String> {
        var hidden = emptySet<String>()
        context.appDataStore.edit { prefs ->
            val keys = prefs.profileKeys("pinned_categories", playlistId) + keyFor("locked_categories", playlistId)
            keys.map { stringSetPreferencesKey(it) }.forEach { key ->
                prefs[key]?.let { chosen -> prefs[key] = chosen + chosen.mapNotNull { renamed[it] } }
            }
            val namesKey = stringPreferencesKey(keyFor(CATEGORY_NAMES_BASE, playlistId))
            val names = parseCategoryNames(prefs[namesKey].orEmpty())
            val moved = renamed.mapNotNull { (old, new) ->
                names[CategoryKind.MOVIE.nameKey(old)]?.let { CategoryKind.MOVIE.nameKey(new) to it }
            }
            if (moved.isNotEmpty()) prefs[namesKey] = gson.toJson(names + moved)
            val locked = prefs[stringSetPreferencesKey(keyFor("locked_categories", playlistId))].orEmpty()
            hidden = renamed.values.filterTo(HashSet()) { it in locked }
        }
        return hidden
    }

    suspend fun setCategoryHidden(categoryId: String, isHidden: Boolean, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringSetPreferencesKey(keyFor("locked_categories", plId))
        context.appDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (isHidden) {
                current.add(categoryId)
            } else {
                current.remove(categoryId)
            }
            prefs[key] = current
            prefs.unmarkNew(listOf(categoryId), plId)
        }
    }

    suspend fun setAllCategoriesHidden(categoryIds: Collection<String>, isHidden: Boolean, playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringSetPreferencesKey(keyFor("locked_categories", plId))
        context.appDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (isHidden) {
                current.addAll(categoryIds)
            } else {
                current.removeAll(categoryIds.toSet())
            }
            prefs[key] = current
            prefs.unmarkNew(categoryIds, plId)
        }
    }

    val subtitleSizeFlow: Flow<String> = context.appDataStore.data.map { it[KEY_SUBTITLE_SIZE] ?: "ORTA" }
    val subtitleColorFlow: Flow<String> = context.appDataStore.data.map { it[KEY_SUBTITLE_COLOR] ?: "BEYAZ" }
    val subtitleDelayMsFlow: Flow<Long> = context.appDataStore.data.map { it[KEY_SUBTITLE_DELAY_MS] ?: 0L }

    val defaultAudioLangFlow: Flow<String> = context.appDataStore.data.map { it[KEY_DEFAULT_AUDIO_LANG] ?: "tr" }
    val defaultSubtitleLangFlow: Flow<String> = context.appDataStore.data.map { it[KEY_DEFAULT_SUBTITLE_LANG] ?: "tr" }
    val playerEngineFlow: Flow<String> = context.appDataStore.data.map { it[KEY_PLAYER_ENGINE] ?: "EXOPLAYER" }

    val appThemeFlow: Flow<String> = context.appDataStore.data.map { it[KEY_APP_THEME] ?: "MIDNIGHT" }

    val autoFrameRateFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_AUTO_FRAME_RATE] ?: true }
    val lightModeFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_LIGHT_MODE] ?: false }
    val keySoundFlow: Flow<KeySoundMode> = context.appDataStore.data.map { KeySoundMode.fromKey(it[KEY_KEY_SOUND]) }
    val autoNextEpisodeFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_AUTO_NEXT_EPISODE] ?: true }
    val controlsTimeoutFlow: Flow<ControlsTimeout> = context.appDataStore.data.map { ControlsTimeout.fromKey(it[KEY_CONTROLS_TIMEOUT]) }
    val tvRemoteMapFlow: Flow<String> = context.appDataStore.data.map { it[KEY_TV_REMOTE_MAP].orEmpty() }
    val autoStartLastChannelFlow: Flow<Boolean> = context.appDataStore.data.map { it[KEY_AUTO_START_LAST_CHANNEL] ?: false }

    @OptIn(ExperimentalCoroutinesApi::class)
    val lastPlayedStreamIdFlow: Flow<Int> = personalIdsFlow.flatMapLatest { (id, pid) ->
        context.appDataStore.data.map { it[intPreferencesKey(personalKey("last_played_stream_id", id, pid))] ?: 0 }
    }

    suspend fun setAppTheme(themeName: String) {
        context.appDataStore.edit { it[KEY_APP_THEME] = themeName }
    }

    suspend fun setSubtitleSize(size: String) {
        context.appDataStore.edit { it[KEY_SUBTITLE_SIZE] = size }
    }

    suspend fun setSubtitleColor(color: String) {
        context.appDataStore.edit { it[KEY_SUBTITLE_COLOR] = color }
    }

    suspend fun setSubtitleDelayMs(delayMs: Long) {
        context.appDataStore.edit { it[KEY_SUBTITLE_DELAY_MS] = delayMs.coerceIn(0L, 5000L) }
    }

    suspend fun setDefaultAudioLang(lang: String) {
        context.appDataStore.edit { it[KEY_DEFAULT_AUDIO_LANG] = lang }
    }

    suspend fun setDefaultSubtitleLang(lang: String) {
        context.appDataStore.edit { it[KEY_DEFAULT_SUBTITLE_LANG] = lang }
    }

    suspend fun setPlayerEngine(engine: String) {
        context.appDataStore.edit { it[KEY_PLAYER_ENGINE] = engine }
    }

    suspend fun setLightMode(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_LIGHT_MODE] = enabled }
    }

    suspend fun setKeySound(mode: KeySoundMode) {
        context.appDataStore.edit { it[KEY_KEY_SOUND] = mode.key }
    }

    suspend fun setAutoNextEpisode(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_AUTO_NEXT_EPISODE] = enabled }
    }

    suspend fun setControlsTimeout(timeout: ControlsTimeout) {
        context.appDataStore.edit { it[KEY_CONTROLS_TIMEOUT] = timeout.key }
    }

    suspend fun setTvRemoteMap(encoded: String) {
        context.appDataStore.edit { it[KEY_TV_REMOTE_MAP] = encoded }
    }

    suspend fun setAutoFrameRate(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_AUTO_FRAME_RATE] = enabled }
    }

    suspend fun setAutoStartLastChannel(enabled: Boolean) {
        context.appDataStore.edit { it[KEY_AUTO_START_LAST_CHANNEL] = enabled }
    }

    val deviceModeFlow: Flow<DeviceMode?> = context.appDataStore.data.map { prefs ->
        val modeStr = prefs[KEY_DEVICE_MODE]
        if (modeStr.isNullOrEmpty()) null
        else {
            try {
                DeviceMode.valueOf(modeStr)
            } catch (e: Exception) {
                logSilentFailure("Kayıtlı cihaz modu geçersiz", e)
                null
            }
        }
    }

    val isDeviceModeSetFlow: Flow<Boolean> = context.appDataStore.data.map { prefs ->
        prefs[KEY_DEVICE_MODE_SET] ?: false
    }

    suspend fun setDeviceMode(mode: DeviceMode) {
        OrientationManager.saveFastCache(context, mode)
        context.appDataStore.edit { prefs ->
            prefs[KEY_DEVICE_MODE] = mode.name
            prefs[KEY_DEVICE_MODE_SET] = true
        }
    }


    val liveLayoutModeFlow: Flow<String> = context.appDataStore.data.map { it[KEY_LIVE_LAYOUT_MODE] ?: LIVE_LAYOUT_CLASSIC }

    val tvCatalogLayoutFlow: Flow<String> = context.appDataStore.data.map { it[KEY_TV_CATALOG_LAYOUT] ?: TV_CATALOG_GROUPS }

    suspend fun setTvCatalogLayout(layout: String) {
        context.appDataStore.edit { it[KEY_TV_CATALOG_LAYOUT] = layout }
    }

    suspend fun setLiveLayoutMode(mode: String) {
        context.appDataStore.edit { it[KEY_LIVE_LAYOUT_MODE] = mode }
    }

    val liveViewModeFlow: Flow<String> = context.appDataStore.data.map { it[KEY_LIVE_VIEW_MODE] ?: LIVE_VIEW_DETAILED }

    suspend fun setLiveViewMode(mode: String) {
        context.appDataStore.edit { it[KEY_LIVE_VIEW_MODE] = mode }
    }

    val portraitCategoryNavStyleFlow: Flow<String> = context.appDataStore.data.map { it[KEY_PORTRAIT_CATEGORY_NAV_STYLE] ?: PORTRAIT_CAT_NAV_CHIPS }

    suspend fun setPortraitCategoryNavStyle(style: String) {
        context.appDataStore.edit { prefs ->
            prefs[KEY_PORTRAIT_CATEGORY_NAV_STYLE] = style
        }
    }

    suspend fun snoozeUpdate(tagName: String, durationHours: Int = 24) {
        val until = System.currentTimeMillis() + (durationHours * 60 * 60 * 1000L)
        context.appDataStore.edit { prefs ->
            prefs[KEY_SNOOZED_UPDATE_TAG] = tagName
            prefs[KEY_SNOOZE_UPDATE_UNTIL] = until
        }
    }

    suspend fun isUpdateSnoozed(tagName: String): Boolean {
        val prefs = context.appDataStore.data.first()
        val snoozedTag = prefs[KEY_SNOOZED_UPDATE_TAG]
        val until = prefs[KEY_SNOOZE_UPDATE_UNTIL] ?: 0L
        val now = System.currentTimeMillis()
        return (snoozedTag == tagName && now < until)
    }

    suspend fun clearUpdateSnooze() {
        context.appDataStore.edit { prefs ->
            prefs.remove(KEY_SNOOZED_UPDATE_TAG)
            prefs.remove(KEY_SNOOZE_UPDATE_UNTIL)
        }
    }

    val vodPrewarmDisabledFlow: Flow<Boolean> = context.appDataStore.data.map { prefs ->
        prefs[KEY_VOD_PREWARM_DISABLED] ?: false
    }

    suspend fun setVodPrewarmDisabled(disabled: Boolean) {
        context.appDataStore.edit { prefs ->
            prefs[KEY_VOD_PREWARM_DISABLED] = disabled
        }
    }

    // ============================================================================
    // EVRENSEL ARAMA: SON ARAMALAR (EN FAZLA 8)
    // ============================================================================

    @OptIn(ExperimentalCoroutinesApi::class)
    val recentSearchesFlow: Flow<List<String>> = personalIdsFlow.flatMapLatest { (id, pid) ->
        val key = stringPreferencesKey(personalKey("recent_searches_json", id, pid))
        context.appDataStore.data
            .map { prefs -> prefs[key] ?: "[]" }
            .distinctUntilChanged()
            .map { json ->
                if (json == "[]") return@map emptyList()
                try {
                    val type = object : TypeToken<List<String>>() {}.type
                    gson.fromJson<List<String>>(json, type) ?: emptyList()
                } catch (e: Exception) {
                    logSilentFailure("Son aramalar verisi okunamadı", e)
                    emptyList()
                }
            }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    suspend fun addRecentSearch(query: String, playlistId: String? = null) {
        val clean = query.trim()
        if (clean.length < 2) return
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("recent_searches_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val currentJson = prefs[key]
            val currentList: MutableList<String> = try {
                if (currentJson != null) {
                    val type = object : TypeToken<List<String>>() {}.type
                    (gson.fromJson<List<String>>(currentJson, type) ?: emptyList()).toMutableList()
                } else mutableListOf()
            } catch (e: Exception) {
                logSilentFailure("Son aramalar verisi okunamadı", e)
                mutableListOf()
            }
            currentList.removeAll { it.equals(clean, ignoreCase = true) }
            currentList.add(0, clean)
            val trimmed = currentList.take(8)
            prefs[key] = gson.toJson(trimmed)
        }
    }

    suspend fun removeRecentSearch(query: String, playlistId: String? = null) {
        val clean = query.trim()
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("recent_searches_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            val currentJson = prefs[key] ?: return@edit
            val currentList: MutableList<String> = try {
                val type = object : TypeToken<List<String>>() {}.type
                (gson.fromJson<List<String>>(currentJson, type) ?: emptyList()).toMutableList()
            } catch (e: Exception) {
                logSilentFailure("Son aramalar verisi okunamadı", e)
                return@edit
            }
            currentList.removeAll { it.equals(clean, ignoreCase = true) }
            prefs[key] = gson.toJson(currentList)
        }
    }

    suspend fun clearRecentSearches(playlistId: String? = null) {
        val plId = playlistId ?: getActivePlaylistId()
        val key = stringPreferencesKey(personalKey("recent_searches_json", plId, getActiveProfileId()))
        context.appDataStore.edit { prefs ->
            prefs.remove(key)
        }
    }

    /**
     * G-075: Bir profilin kişisel kayıtlarını siler (adı "__p_<profil>" ile bitenler). Ana profil için hiçbir şey yapmaz.
     */
    suspend fun clearProfileData(profileId: String) {
        if (profileId.isBlank() || profileId == MAIN_PROFILE) return
        val suffix = "__p_$profileId"
        context.appDataStore.edit { prefs ->
            val matching = prefs.asMap().keys.filter { it.name.endsWith(suffix) }
            for (k in matching) {
                prefs.remove(k)
            }
        }
    }

    /**
     * Bir oynatma listesi silindiğinde o listeye ait tüm özel tercihleri temizler.
     */
    suspend fun removePlaylistPreferences(playlistId: String) {
        val baseKeys = listOf(
            "fav_live", "fav_vod", "fav_series",
            "watch_progress_json", "episode_refs_json",
            "locked_categories",
            "pinned_categories",
            "recent_live_channels_json",
            "recent_searches_json",
            REMINDERS_BASE,
            "live_channel_groups_json", "favorite_live_order_json", // G-081
            "last_played_stream_id", NEW_CONTENT_BASE, SERIES_FOLLOW_BASE, SEEN_CATEGORIES_BASE, NEW_CATEGORIES_BASE, CATEGORY_NAMES_BASE,
            "is_playlist_synced", "last_sync_timestamp", "epg_last_sync", "epg_last_failure", "playlist_full_sync",
            "exp_date", "max_connections", "active_connections", "status", "is_trial", "created_at"
        )
        context.appDataStore.edit { prefs ->
            for (base in baseKeys) {
                val targetName = keyFor(base, playlistId)
                // G-075: Profillere ait kopyalar ("...__p_<profil>") da silinir.
                val matching = prefs.asMap().keys.filter { it.name == targetName || it.name.startsWith("${targetName}__p_") }
                for (k in matching) {
                    prefs.remove(k)
                }
            }
            val shrunkPrefix = shrunkSyncKey(com.tivimax.player.data.playlist.PlaylistRepository.dbNameFor(playlistId), "")
            prefs.asMap().keys.filter { it.name.startsWith(shrunkPrefix) }.forEach { prefs.remove(it) }
        }
    }
}

/** G-057: Yutulan hatayı kaydeder. Mesajda adres/kimlik bilgisi olmasın diye yalnızca hata türü yazılır. */
private fun logSilentFailure(what: String, e: Throwable) {
    try {
        android.util.Log.w("UserPreferences", "$what (${e.javaClass.simpleName})")
    } catch (_: Throwable) {
        // sessiz: JVM birim test ortamında Android Log mock'lu olmayabilir
    }
}
