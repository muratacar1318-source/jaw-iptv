package com.tivimax.player.ui

import android.app.Application
import com.tivimax.player.util.UserMessages
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.local.AppDatabase
import com.tivimax.player.data.local.entity.*
import com.tivimax.player.data.model.*
import com.tivimax.player.data.playlist.Playlist
import com.tivimax.player.data.playlist.PlaylistAutoUpdate
import com.tivimax.player.data.playlist.PlaylistRepository
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.data.profile.ProfileRepository
import com.tivimax.player.data.network.BoundedDns
import com.tivimax.player.data.network.UrlParts
import com.tivimax.player.data.repository.XtreamRepository
import com.tivimax.player.player.AspectRatioMode
import com.tivimax.player.player.VideoQuality
import com.tivimax.player.player.TiviPlayerManager
import com.tivimax.player.ui.live.LiveChannelSearch
import com.tivimax.player.ui.vm.holdWhile
import com.tivimax.player.ui.vm.nullUntilRead
import com.tivimax.player.ui.vm.restartOnDatabaseChange
import com.tivimax.player.ui.main.HomeTab
import com.tivimax.player.ui.tv.guide.TvRemoteMap
import com.tivimax.player.ui.vm.toEpgProgram
import com.tivimax.player.ui.vm.EpisodeOrder
import com.tivimax.player.ui.vm.canResumeEpisode
import com.tivimax.player.ui.vm.containsEpisode
import com.tivimax.player.ui.vm.continueEpisodes
import com.tivimax.player.ui.vm.toEpisode
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tivimax.player.data.preferences.ControlsTimeout
import com.tivimax.player.data.preferences.CategoryKind
import com.tivimax.player.data.preferences.EpisodeRef
import com.tivimax.player.ui.catalog.CatalogGroups
import com.tivimax.player.data.preferences.KeySoundMode
import com.tivimax.player.data.preferences.WatchProgress
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.util.DeviceMode
import com.tivimax.player.util.OrientationManager
import com.tivimax.player.util.detectRecommendedDeviceMode
import android.os.SystemClock
import android.util.Log
import com.tivimax.player.BuildConfig

private const val TAG_TIMING = "VodTiming"
private const val DETAIL_CACHE_SIZE = 40
// TV'de afiş üzerinde bu kadar durulursa detay bilgisi önceden çekilir (hızlı kaydırmada istek fırtınası olmaz)
private const val DETAIL_PREFETCH_DWELL_MS = 450L

// Güncelleme adımları: 1 kategoriler, 2 kanallar, 3 filmler, 4 diziler
private const val SYNC_STEP_LIVE = 2
private const val SYNC_STEP_VOD = 3
private const val SYNC_STEP_SERIES = 4
private const val BANNER_VISIBLE_MS = 10_000L
private const val EPG_CHECK_INTERVAL_MS = 60 * 60_000L
// Film/dizi ekranından çıkılınca listenin bellekte tutulduğu süre
private const val CATALOG_RELEASE_MS = 90_000L

/** Film ve dizi raflarında "Son izlenenler" satırının en fazla afiş sayısı. */
private const val CATALOG_SHELF_ITEMS = 20

sealed class Screen {
    object Splash : Screen()
    object DeviceModeSetup : Screen()
    object Login : Screen()
    object PlaylistSync : Screen()
    object Home : Screen()
    data class Player(
        val streamUrl: String,
        val title: String,
        val isLive: Boolean,
        val streamId: Int,
        val categoryId: String = "",
        val startPositionMs: Long = 0L
    ) : Screen()
    data class VodDetail(val vodStream: VodStream) : Screen()
    data class SeriesDetail(val seriesStream: SeriesStream) : Screen()
    object Search : Screen()
}

enum class SearchFilter(val title: String) {
    ALL("Tümü"),
    LIVE("Canlı TV"),
    MOVIES("Filmler"),
    SERIES("Diziler"),
    PROGRAMS("Programlar")
}

enum class SyncStepStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

data class SyncStepInfo(
    val stepNumber: Int,
    val title: String,
    val status: SyncStepStatus = SyncStepStatus.PENDING,
    val detailText: String = "",
    val progress: Float = 0f,
    val errorMessage: String? = null
)

data class PlaylistSyncState(
    val isSyncing: Boolean = false,
    val currentStepIndex: Int = 1,
    val steps: List<SyncStepInfo> = listOf(
        SyncStepInfo(1, "Kategoriler alınıyor (Canlı TV, Film ve Dizi)..."),
        SyncStepInfo(2, "Canlı TV kanalları kaydediliyor..."),
        SyncStepInfo(3, "Filmler hazırlanıyor..."),
        SyncStepInfo(4, "Diziler hazırlanıyor..."),
        SyncStepInfo(5, "Son hazırlıklar yapılıyor...")
    ),
    val isCompleted: Boolean = false,
    val failedStepIndex: Int? = null,
    val errorMessage: String? = null
) {
    val isLiveReady: Boolean
        get() = steps.getOrNull(0)?.status == SyncStepStatus.COMPLETED &&
                steps.getOrNull(1)?.status == SyncStepStatus.COMPLETED

    val overallPercentage: Int
        get() {
            if (isCompleted) return 100
            val completed = steps.count { it.status == SyncStepStatus.COMPLETED }
            val active = steps.firstOrNull { it.status == SyncStepStatus.IN_PROGRESS }
            val p = active?.progress?.coerceIn(0f, 1f) ?: 0f
            // G-082: M3U listede adım sayısı 4, Xtream'de 5
            return (((completed + p) / steps.size.coerceAtLeast(1).toFloat()) * 100).toInt().coerceIn(0, 99)
        }
}

/** G-082: M3U listenin eşitleme adımları (Xtream adımları PlaylistSyncState varsayılanındadır). */
val M3U_SYNC_STEPS: List<SyncStepInfo> = listOf(
    SyncStepInfo(1, "Liste indiriliyor..."),
    SyncStepInfo(2, "Kanallar kaydediliyor..."),
    SyncStepInfo(3, "Filmler kaydediliyor..."),
    SyncStepInfo(4, "Program rehberi hazırlanıyor...")
)

/** G-029: Ana ekrandaki arka plan güncelleme şeridinin durumu. */
enum class BackgroundSyncStatus { HIDDEN, RUNNING, DONE, FAILED, STOPPED }

@OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    val repository = XtreamRepository(application)
    val preferences = UserPreferences(application)
    val playlistRepository = PlaylistRepository(application)
    val backupManager = com.tivimax.player.data.backup.BackupManager(application)

    /** Ekran kapansa da yarıda kalmaz. Hata metni (BackupException) kullanıcıya gösterilebilir. */
    suspend fun restoreBackup(text: String): Result<String> = viewModelScope.async {
        backupManager.import(text).map { summary ->
            // Öteki liste ve profillerin hatırlatıcıları da kurulsun; etkin olanınkini akış zaten kurar
            withContext(Dispatchers.Default) {
                com.tivimax.player.data.reminder.ReminderScheduler.scheduleAll(
                    getApplication(), preferences.storedProgramReminders()
                )
            }
            // Cihazda hiç liste yoktu: yedekteki etkin liste açılır, içerik iner
            summary.openPlaylistId?.let { switchPlaylist(it) }
            summary.message
        }
    }.await()

    /** Telefondan kurulum: karekodla açılan sayfadan gelen bilgiler. */
    val phoneSetup by lazy {
        com.tivimax.player.ui.transfer.PhoneSetupController(
            scope = viewModelScope,
            onAddAccount = { name, server, user, pass -> awaitPlaylist { done -> addPlaylist(name, server, user, pass, done) } },
            onAddM3u = { name, url, epg -> awaitPlaylist { done -> addM3uPlaylist(name, url, epg, done) } },
            exportBackup = { backupManager.export() },
            importBackup = { restoreBackup(it) }
        )
    }

    private suspend fun awaitPlaylist(add: ((Result<Playlist>) -> Unit) -> Unit): Result<String> =
        kotlinx.coroutines.suspendCancellableCoroutine { waiting ->
            add { result ->
                val shown = result.fold(
                    onSuccess = { Result.success("\"${it.name}\" eklendi.") },
                    onFailure = { Result.failure(Exception(_loginError.value ?: "Liste eklenemedi. Bilgilerini kontrol et.")) }
                )
                // Hata telefonda ve kurulum penceresinde gösterilir; altta kalan formda bir daha çıkmasın
                _loginError.value = null
                if (waiting.isActive) waiting.resume(shown)
            }
        }
    val profileRepository = ProfileRepository(application)
    val playlists: StateFlow<List<Playlist>> = playlistRepository.playlistsFlow
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList()
        )
    val activePlaylist: StateFlow<Playlist?> = playlistRepository.activePlaylistFlow
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            null
        )
    val playerManager = TiviPlayerManager(application)
    val autoUpdateManager = com.tivimax.player.data.update.AutoUpdateManager(application)
    val whatsNew = com.tivimax.player.ui.whatsnew.WhatsNewController(application, viewModelScope)
    val vodPrewarmer = com.tivimax.player.player.VodPrewarmer(
        playerManager = playerManager,
        preferences = preferences,
        coroutineScope = viewModelScope,
        isBusyProvider = {
            playerManager.isPlaying.value ||
            playerManager.isBuffering.value ||
            playerManager.isDualViewActive.value ||
            isMiniPlayerActive.value ||
            activePreviewChannel.value != null
        }
    )

    // Cihaz Modu (Telefon / Tablet / TV)
    private val _deviceMode = MutableStateFlow<DeviceMode>(
        OrientationManager.getFastCachedDeviceMode(application) ?: application.detectRecommendedDeviceMode()
    )
    val deviceMode: StateFlow<DeviceMode> = _deviceMode.asStateFlow()

    val isDeviceModeSet: StateFlow<Boolean> = preferences.isDeviceModeSetFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        OrientationManager.getFastCachedDeviceMode(application) != null
    )

    // Navigasyon Durumu & Geri Yığını (BackStack)
    private val backStack = ArrayDeque<Screen>()
    private val _currentScreen = MutableStateFlow<Screen>(Screen.Splash)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    // Merkezi Tam Ekran Video Durumu (Tüm Tam Ekran Yolları)
    private val _isVideoFullscreen = MutableStateFlow(false)
    val isVideoFullscreen: StateFlow<Boolean> = _isVideoFullscreen.asStateFlow()

    fun setVideoFullscreen(fullscreen: Boolean) {
        _isVideoFullscreen.value = fullscreen
    }

    fun navigateTo(screen: Screen, addToBackStack: Boolean = true) {
        if (addToBackStack) {
            val current = _currentScreen.value
            if (current != screen && !(current is Screen.Player && screen is Screen.Player)) {
                backStack.addLast(current)
            }
        }
        _currentScreen.value = screen
        if (screen is Screen.Player) {
            _isVideoFullscreen.value = true
        } else {
            _isVideoFullscreen.value = false
        }
    }

    fun navigateBack(): Boolean {
        if (backStack.isNotEmpty()) {
            val previous = backStack.removeLast()
            _currentScreen.value = previous
            if (previous !is Screen.Player) {
                _isVideoFullscreen.value = false
            }
            return true
        }
        return false
    }

    /** Ekran açık mı ya da oynatıcının altında bekliyor mu? Geri dönünce detay yeniden yüklenmez, bilgi hazır olmalı. */
    private fun isOpenOrBehind(match: (Screen) -> Boolean): Boolean =
        match(_currentScreen.value) || backStack.any(match)

    // Aktif Ana Menü Sekmesi (Film veya Dizi detayından geri dönünce konumu ve kategoriyi korur)
    val selectedHomeTab = MutableStateFlow(startHomeTab())

    /** TV'de uygulama doğrudan TV rehberiyle, telefonda Ana sayfa ile açılır. */
    private fun startHomeTab(): HomeTab =
        if (_deviceMode.value == DeviceMode.TV) HomeTab.LIVE_TV else HomeTab.DASHBOARD

    /** TV'de rehber dışından (arama, hatırlatma, numara) açılan kanalın tam ekran gelmesini ister. */
    val tvFullScreenRequested = MutableStateFlow(false)

    fun setSelectedHomeTab(tab: HomeTab) {
        if (selectedHomeTab.value != tab) {
            if (tab != HomeTab.LIVE_TV) {
                detachMiniPlayer()
            }
            selectedHomeTab.value = tab
        }
    }

    /** Ana sayfadaki "Tümünü gör": Canlı TV'yi doğrudan o grupla açar. */
    fun openLiveGroup(group: String) {
        setLiveSearchQuery("")
        selectedLiveCategory.value = group
        setSelectedHomeTab(HomeTab.LIVE_TV)
    }

    fun openNewestMovies() {
        // Başka yerden "Tümünü gör" ile gelinirken önceden açık kalan süzgeç sonuçları eksiltmesin
        catalogFilters.movies.value = com.tivimax.player.ui.catalog.CatalogFilter()
        setVodSearchQuery("")
        // M3U listede eklenme tarihi yok
        loadVodStreams(if (activePlaylist.value?.isM3u == true) "all" else CatalogGroups.NEWEST)
        setSelectedHomeTab(HomeTab.MOVIES)
    }

    fun openNewestSeries() {
        catalogFilters.series.value = com.tivimax.player.ui.catalog.CatalogFilter()
        setSeriesSearchQuery("")
        loadSeriesStreams(CatalogGroups.NEWEST)
        setSelectedHomeTab(HomeTab.SERIES)
    }

    // Oturum Durumu
    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _loginLoading = MutableStateFlow(false)
    val loginLoading: StateFlow<Boolean> = _loginLoading.asStateFlow()

    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    /** Ayarlar'daki liste formunun hatası, sonra açılan giriş ekranında görünmesin. */
    fun clearLoginError() {
        _loginError.value = null
    }

    val userInfo = MutableStateFlow<XtreamUserInfo?>(null)

    /** Oturum her sıfırlandığında (liste değişimi, çıkış) artar; içerik akışları kategorileri yeniden bekler. */
    private val sessionEpoch = MutableStateFlow(0)

    /**
     * Liste değişince (oturum sıfırlanır ya da veritabanı değişir) kategoriler yeniden gelene dek içerik gösterilmez:
     * kategorisi bilinmeyen içerikte +18 süzgeci çalışmaz. Değişim başına bir kez, en fazla 2 sn beklenir
     * (kategorisi olmayan liste takılmaz).
     */
    private inner class CategoryGate(
        private val categories: StateFlow<List<Any>>,
        private val clearContent: () -> Unit
    ) {
        private var seenEpoch = sessionEpoch.value
        private var seenDb: Any? = repository.activeDbFlow.value

        suspend fun await(epoch: Int, db: Any?) {
            val isNewDb = db != null && db !== seenDb
            if (epoch == seenEpoch && !isNewDb) return
            if (categories.value.isEmpty()) {
                clearContent()
                kotlinx.coroutines.withTimeoutOrNull(2_000L) { categories.first { it.isNotEmpty() } }
            }
            seenEpoch = epoch
            if (db != null) seenDb = db
        }
    }

    // Canlı TV Verileri
    val liveCategories = MutableStateFlow<List<LiveCategory>>(emptyList())
    val liveStreams = MutableStateFlow<List<LiveStream>>(emptyList())
    val selectedLiveCategory = MutableStateFlow<String>("all")
    val liveLoading = MutableStateFlow(false)
    /** Son içerik indirmesi başarısız mı? Boş ekranda "içerik yok" yerine hata ve "Tekrar dene" gösterilir. */
    val liveLoadFailed = MutableStateFlow(false)
    val liveSearchQuery = MutableStateFlow("")
    val currentEpgList = MutableStateFlow<List<EpgProgram>>(emptyList())

    // VOD (Film) Verileri
    val vodCategories = MutableStateFlow<List<VodCategory>>(emptyList())
    val vodStreams = MutableStateFlow<List<VodStream>>(emptyList())
    val selectedVodCategory = MutableStateFlow<String>("all")
    val vodLoading = MutableStateFlow(false)
    val vodLoadFailed = MutableStateFlow(false)
    val vodSearchQuery = MutableStateFlow("")
    val currentVodDetail = MutableStateFlow<VodInfoResponse?>(null)
    val currentVodDetailFailed = MutableStateFlow(false)

    // Dizi Verileri
    val seriesCategories = MutableStateFlow<List<SeriesCategory>>(emptyList())
    val seriesStreams = MutableStateFlow<List<SeriesStream>>(emptyList())
    val selectedSeriesCategory = MutableStateFlow<String>("all")
    val seriesLoading = MutableStateFlow(false)
    val seriesLoadFailed = MutableStateFlow(false)
    val seriesSearchQuery = MutableStateFlow("")
    val currentSeriesInfo = MutableStateFlow<SeriesInfoResponse?>(null)

    private val _seriesDetailLoading = MutableStateFlow(false)
    val seriesDetailLoading: StateFlow<Boolean> = _seriesDetailLoading.asStateFlow()

    private val _seriesDetailError = MutableStateFlow<String?>(null)
    val seriesDetailError: StateFlow<String?> = _seriesDetailError.asStateFlow()

    // Katalog Raf / Izgara Görünüm Modu (Navigasyonlar arası korunur)
    private val _vodUseShelfMode = MutableStateFlow(true)
    val vodUseShelfMode: StateFlow<Boolean> = _vodUseShelfMode.asStateFlow()
    fun setVodUseShelfMode(enabled: Boolean) {
        _vodUseShelfMode.value = enabled
    }

    private val _seriesUseShelfMode = MutableStateFlow(true)
    val seriesUseShelfMode: StateFlow<Boolean> = _seriesUseShelfMode.asStateFlow()
    fun setSeriesUseShelfMode(enabled: Boolean) {
        _seriesUseShelfMode.value = enabled
    }

    // G-054: Kategori yönetimi ve ebeveyn kilidi ui/vm/CategoryAccessController.kt'ye taşındı.
    // Eski public adlar aynen ileri yönlendirilir. Favoriler/önizlemelerden ÖNCE kurulur (başlatma sırası).
    private val categoryAccess = com.tivimax.player.ui.vm.CategoryAccessController(
        scope = viewModelScope,
        preferences = preferences,
        liveCategories = liveCategories,
        vodCategories = vodCategories,
        seriesCategories = seriesCategories,
        isKidsProfileFlow = profileRepository.activeProfileFlow.map { it.isKids }.distinctUntilChanged(),
        sessionEpoch = sessionEpoch
    )
    val isKidsProfile: StateFlow<Boolean> get() = categoryAccess.isKidsProfile
    val hiddenCategories: StateFlow<Set<String>> get() = categoryAccess.hiddenCategories
    val pinnedCategories: StateFlow<Set<String>> get() = categoryAccess.pinnedCategories
    val isParentalUnlocked: StateFlow<Boolean> get() = categoryAccess.isParentalUnlocked
    val parentalPin: StateFlow<String> get() = categoryAccess.parentalPin
    val blockedLiveCategoryIds: StateFlow<Set<String>> get() = categoryAccess.blockedLiveCategoryIds
    val blockedVodCategoryIds: StateFlow<Set<String>> get() = categoryAccess.blockedVodCategoryIds
    val blockedSeriesCategoryIds: StateFlow<Set<String>> get() = categoryAccess.blockedSeriesCategoryIds
    // İçerik süzgeçleri: engelli kategoriler; kategoriler bu oturumda henüz okunmadıysa null. Liste yayınlayan
    // bütün akışlar bunlarla süzülür ve null iken boş liste verir (kategorisi bilinmeyen içerik gösterilmez).
    private val liveContentFilter: StateFlow<Set<String>?> get() = categoryAccess.liveContentFilter
    private val vodContentFilter: StateFlow<Set<String>?> get() = categoryAccess.vodContentFilter
    private val seriesContentFilter: StateFlow<Set<String>?> get() = categoryAccess.seriesContentFilter
    val hasAdultLiveCategory: StateFlow<Boolean> get() = categoryAccess.hasAdultLiveCategory
    val hasAdultVodCategory: StateFlow<Boolean> get() = categoryAccess.hasAdultVodCategory
    val hasAdultSeriesCategory: StateFlow<Boolean> get() = categoryAccess.hasAdultSeriesCategory
    val visibleLiveCategories: StateFlow<List<LiveCategory>> get() = categoryAccess.visibleLiveCategories
    val visibleVodCategories: StateFlow<List<VodCategory>> get() = categoryAccess.visibleVodCategories
    val sortCategoriesByName: StateFlow<Boolean> get() = categoryAccess.sortByName
    /** Kullanıcının verdiği kategori adları (bkz. CategoryKind.nameKey); +18 süzgeci hep listedeki ada bakar. */
    val categoryNames: StateFlow<Map<String, String>> get() = categoryAccess.categoryNames
    val newCategories: StateFlow<Set<String>> get() = categoryAccess.newCategories

    fun acknowledgeNewCategories(ids: Set<String>) = categoryAccess.acknowledgeNewCategories(ids)
    fun renameCategory(kind: CategoryKind, categoryId: String, name: String?) = categoryAccess.renameCategory(kind, categoryId, name)

    init {
        repository.onCategoriesSeen = { seen, existing -> preferences.registerCategories(seen, existing) }
    }

    val visibleSeriesCategories: StateFlow<List<SeriesCategory>> get() = categoryAccess.visibleSeriesCategories

    fun isAdultCategory(name: String): Boolean = categoryAccess.isAdultCategory(name)
    fun toggleCategoryHidden(categoryId: String, isHidden: Boolean) = categoryAccess.toggleCategoryHidden(categoryId, isHidden)
    fun setAllCategoriesHidden(categoryIds: Collection<String>, isHidden: Boolean) = categoryAccess.setAllCategoriesHidden(categoryIds, isHidden)
    fun toggleCategoryPinned(categoryId: String) = categoryAccess.toggleCategoryPinned(categoryId)
    fun unlockParental(pin: String): Boolean = categoryAccess.unlockParental(pin)
    fun createParentalPin(pin: String, repeat: String): Boolean = categoryAccess.createParentalPin(pin, repeat)
    fun lockParental() = categoryAccess.lockParental()
    fun setParentalPin(newPin: String) = categoryAccess.setParentalPin(newPin)
    fun toggleCategoryHidden(categoryId: String) = categoryAccess.toggleCategoryHidden(categoryId)

    // G-075/G-076: Profiller. Favori, ilerleme, son kanallar vb. UserPreferences'ta aktif profil kimliğine bağlıdır.
    val profiles: StateFlow<List<Profile>> = profileRepository.profilesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileRepository.defaultProfiles())
    val activeProfile: StateFlow<Profile> = profileRepository.activeProfileFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileRepository.defaultProfiles().first())
    val askProfileOnStart: StateFlow<Boolean> = profileRepository.askProfileOnStartFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _showProfileSelect = MutableStateFlow(false)
    /** "Kim izliyor?" ekranı açık mı? (Açılışta 2+ profil varsa ve ayar açıksa, ya da üst çubuktaki rozete dokununca.) */
    val showProfileSelect: StateFlow<Boolean> = _showProfileSelect.asStateFlow()

    fun openProfileSelect() {
        if (profiles.value.size >= 2) _showProfileSelect.value = true
    }

    fun closeProfileSelect() {
        _showProfileSelect.value = false
    }

    fun selectProfile(id: String) {
        viewModelScope.launch {
            if (profileRepository.getProfiles().none { it.id == id }) return@launch
            profileRepository.setActive(id)
            lockParental() // Profil değişince +18 kilidi tekrar kapanır
            lastPlayedLiveChannel.value = null
            _showProfileSelect.value = false
        }
    }

    fun addProfile(name: String, colorIndex: Int, isKids: Boolean) {
        viewModelScope.launch { profileRepository.add(name, colorIndex, isKids) }
    }

    fun updateProfile(profile: Profile) {
        viewModelScope.launch { profileRepository.update(profile) }
    }

    fun removeProfile(id: String) {
        viewModelScope.launch { profileRepository.remove(id) }
    }

    fun setAskProfileOnStart(ask: Boolean) {
        viewModelScope.launch { profileRepository.setAskProfileOnStart(ask) }
    }

    /** Uzun ömürlü veritabanı akışları için: kapanan veritabanının hatası boş liste sayılır, yenisi açılınca sürer. */
    private fun <T> Flow<List<T>>.survivingDatabaseClose(): Flow<List<T>> =
        restartOnDatabaseChange(repository.activeDbFlow) { e ->
            Log.w("MainViewModel", "Liste akışı okunamadı (${e.javaClass.simpleName})")
            emptyList()
        }

    // Ana Sayfa Son Eklenen Film ve Dizi Önizlemeleri (Room LIMIT 20 + Yetişkin Filtreli)
    // Bir kez okunur ve elde tutulur (20 kayıt); ana sayfaya her dönüşte tablo yeniden sıralanmaz.
    val recentVodPreview: StateFlow<List<VodStream>> =
        combine(vodCategories, vodContentFilter, activePlaylist.map { it?.isM3u == true }) { cats, blocked, isM3u ->
            // Kategorisiz listede önizleme gösterilmez; M3U listede eklenme tarihi olmadığı için raf rastgele dolardı
            if (cats.isEmpty() || isM3u) null else blocked
        }
            .distinctUntilChanged()
            .flatMapLatest { blocked ->
                if (blocked == null) {
                    flowOf(emptyList())
                } else {
                    repository.getRecentVodStreamsFlow(excludedCategoryIds = blocked, limit = 20)
                        .holdWhile(writingStep(SYNC_STEP_VOD))
                        .map { list -> AdultFilter.filterBlocked(list, blocked) { it.categoryId } }
                }
            }
            .flowOn(Dispatchers.Default)
            .survivingDatabaseClose()
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val recentSeriesPreview: StateFlow<List<SeriesStream>> =
        combine(seriesCategories, seriesContentFilter) { cats, blocked ->
            // Kategorisiz listede önizleme gösterilmez
            if (cats.isEmpty()) null else blocked
        }
            .distinctUntilChanged()
            .flatMapLatest { blocked ->
                if (blocked == null) {
                    flowOf(emptyList())
                } else {
                    repository.getRecentSeriesStreamsFlow(excludedCategoryIds = blocked, limit = 20)
                        .holdWhile(writingStep(SYNC_STEP_SERIES))
                        .map { list -> AdultFilter.filterBlocked(list, blocked) { it.categoryId } }
                }
            }
            .flowOn(Dispatchers.Default)
            .survivingDatabaseClose()
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Favoriler & Son İzlenenler
    val favoriteLiveIds = preferences.favoriteLiveFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val favoriteVodIds = preferences.favoriteVodFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val favoriteSeriesIds = preferences.favoriteSeriesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    
    // Tüm Veritabanındaki Favoriler (Kategori Bağımsız, Room DAO Optimize & Yetişkin Filtreli)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val favoriteLiveStreams: StateFlow<List<LiveStream>> =
        combine(favoriteLiveIds, liveContentFilter) { ids, blocked -> ids to blocked }
            .flatMapLatest { (ids, blocked) ->
                val intIds = ids.mapNotNull { it.toIntOrNull() }
                if (blocked == null || intIds.isEmpty()) flowOf(emptyList())
                else repository.getLiveStreamsByIdsFlow(intIds)
                    .map { list -> AdultFilter.filterBlocked(list, blocked) { it.categoryId } }
            }
            // G-081: Kullanıcının belirlediği favori sırası
            .combine(preferences.favoriteLiveOrderFlow) { list, order ->
                com.tivimax.player.ui.live.groups.LiveGroups.applyOrder(list, order)
            }
            .flowOn(Dispatchers.Default)
            .survivingDatabaseClose()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val favoriteVodStreams: StateFlow<List<VodStream>> =
        combine(favoriteVodIds, vodContentFilter) { ids, blocked -> ids to blocked }
            .flatMapLatest { (ids, blocked) ->
                val intIds = ids.mapNotNull { it.toIntOrNull() }
                if (blocked == null || intIds.isEmpty()) flowOf(emptyList())
                else repository.getVodStreamsByIdsFlow(intIds)
                    .map { list -> AdultFilter.filterBlocked(list, blocked) { it.categoryId } }
            }
            .flowOn(Dispatchers.Default)
            .survivingDatabaseClose()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val favoriteSeriesStreams: StateFlow<List<SeriesStream>> =
        combine(favoriteSeriesIds, seriesContentFilter) { ids, blocked -> ids to blocked }
            .flatMapLatest { (ids, blocked) ->
                val intIds = ids.mapNotNull { it.toIntOrNull() }
                if (blocked == null || intIds.isEmpty()) flowOf(emptyList())
                else repository.getSeriesStreamsByIdsFlow(intIds)
                    .map { list -> AdultFilter.filterBlocked(list, blocked) { it.categoryId } }
            }
            .flowOn(Dispatchers.Default)
            .survivingDatabaseClose()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentChannels = MutableStateFlow<List<LiveStream>>(emptyList())

    // Filmler ve Dizilerin en üstündeki hazır gruplar (bkz. CatalogGroups): sunucu kategorisi değildirler
    private fun movieGroup(group: String): Flow<List<VodStream>> = vodContentFilter.flatMapLatest { blocked ->
        if (blocked == null) return@flatMapLatest flowOf(emptyList())
        when (group) {
            CatalogGroups.NEWEST -> repository.getRecentVodStreamsFlow(blocked, CatalogGroups.MAX_ITEMS)
            CatalogGroups.FAVORITES -> preferences.favoriteVodFlow.distinctUntilChanged()
                .flatMapLatest { ids -> repository.getVodStreamsByIdsFlow(ids.mapNotNull { it.toIntOrNull() }) }
            else -> preferences.watchProgressMapFlow.map { CatalogGroups.recentMovieIds(it) }.distinctUntilChanged()
                .flatMapLatest { ids ->
                    repository.getVodStreamsByIdsFlow(ids).map { rows -> CatalogGroups.inOrder(ids, rows) { it.streamId } }
                }
        }.map { list -> AdultFilter.filterBlocked(list, blocked) { it.categoryId } }
    }.map { if (group == CatalogGroups.FAVORITES) it else it.take(CatalogGroups.MAX_ITEMS) }

    private fun seriesGroup(group: String): Flow<List<SeriesStream>> = seriesContentFilter.flatMapLatest { blocked ->
        if (blocked == null) return@flatMapLatest flowOf(emptyList())
        when (group) {
            CatalogGroups.NEWEST -> repository.getRecentSeriesStreamsFlow(blocked, CatalogGroups.MAX_ITEMS)
            CatalogGroups.FAVORITES -> preferences.favoriteSeriesFlow.distinctUntilChanged()
                .flatMapLatest { ids -> repository.getSeriesStreamsByIdsFlow(ids.mapNotNull { it.toIntOrNull() }) }
            else -> preferences.episodeRefsFlow.map { CatalogGroups.recentSeriesIds(it) }.distinctUntilChanged()
                .flatMapLatest { ids ->
                    repository.getSeriesStreamsByIdsFlow(ids).map { rows -> CatalogGroups.inOrder(ids, rows) { it.seriesId } }
                }
        }.map { list -> AdultFilter.filterBlocked(list, blocked) { it.categoryId } }
    }.map { if (group == CatalogGroups.FAVORITES) it else it.take(CatalogGroups.MAX_ITEMS) }

    /** Raf düzeninde en üstte duran "Son izlenenler" rafı. */
    val recentMovies: StateFlow<List<VodStream>> = movieGroup(CatalogGroups.RECENTS)
        .map { it.take(CATALOG_SHELF_ITEMS) }
        .flowOn(Dispatchers.Default)
        .survivingDatabaseClose()
        // Baştan hazır tutulur: raf sonradan gelseydi listenin üstünde, görünmeyen yerde kalırdı
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recentSeries: StateFlow<List<SeriesStream>> = seriesGroup(CatalogGroups.RECENTS)
        .map { it.take(CATALOG_SHELF_ITEMS) }
        .flowOn(Dispatchers.Default)
        .survivingDatabaseClose()
        // Baştan hazır tutulur: raf sonradan gelseydi listenin üstünde, görünmeyen yerde kalırdı
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Güncellemeyle gelen yeni film ve diziler: ekranda küçük bir kartla bir kez gösterilir
    val newContent = com.tivimax.player.ui.vm.NewContentController(
        scope = viewModelScope,
        repository = repository,
        preferences = preferences,
        movieFilter = vodContentFilter,
        seriesFilter = seriesContentFilter
    )
    val isNewContentVisible: StateFlow<Boolean> get() = newContent.isVisible

    /** "Sana özel" önerileri ve detaydaki "Benzerleri". */
    val recommendations = com.tivimax.player.ui.vm.RecommendationController(
        scope = viewModelScope,
        repository = repository,
        preferences = preferences,
        movieFilter = vodContentFilter,
        seriesFilter = seriesContentFilter
    )

    /** İzlenen ve favori dizilere gelen yeni bölümler. */
    val seriesFollow = com.tivimax.player.ui.vm.SeriesFollowController(
        scope = viewModelScope, repository = repository, preferences = preferences, seriesFilter = seriesContentFilter
    )
    private var seriesFollowJob: Job? = null

    /** TV'de kanal sıralama ekranı açık mı? Yeni içerik kartı o sırada odağı almaz. */
    val isArrangingChannels = MutableStateFlow(false)

    /** Son tuş ya da dokunuş; yeni içerik kartı kullanıcı bir şeyle uğraşırken açılmasın diye tutulur. */
    @Volatile
    var lastUserActionMs: Long = SystemClock.elapsedRealtime()

    // Kategori İçerik & Detay İşleri
    private var liveStreamJob: Job? = null
    private var vodStreamJob: Job? = null
    private var seriesStreamJob: Job? = null
    private var liveCategoriesJob: Job? = null
    private var vodCategoriesJob: Job? = null
    private var seriesCategoriesJob: Job? = null
    private var vodDetailJob: Job? = null
    private var seriesDetailJob: Job? = null
    private var detailPrefetchJob: Job? = null

    // Detay önbelleği: aynı film/diziye dönüşte ağ beklemeden anında açılır.
    // Yalnız ana iş parçacığında okunur/yazılır; liste değişince resetSessionState() temizler.
    private class CachedVodInfo(val response: VodInfoResponse, val enriched: Boolean)
    private val vodInfoCache = object : LinkedHashMap<Int, CachedVodInfo>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, CachedVodInfo>?) = size > DETAIL_CACHE_SIZE
    }
    /** TV ana sayfası: imlecin durduğu filmin konusu, türü ve görseli (film kimliğiyle). */
    val focusedVodInfo = MutableStateFlow<Pair<Int, VodDetailInfo>?>(null)
    private val seriesInfoCache = object : LinkedHashMap<Int, SeriesInfoResponse>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, SeriesInfoResponse>?) = size > DETAIL_CACHE_SIZE
    }
    private var channelEpgJob: Job? = null
    private var playJob: Job? = null
    private var isDemoMode: Boolean = false

    // ============================================================================
    // EVRENSEL ARAMA (UNIVERSAL SEARCH)
    // ============================================================================

    // G-054: Evrensel arama ui/vm/UniversalSearchController.kt'ye taşındı; eski public adlar aynen ileri yönlendirilir.
    private val universalSearch = com.tivimax.player.ui.vm.UniversalSearchController(
        scope = viewModelScope,
        repository = repository,
        preferences = preferences,
        allowedLiveCategoryIds = { visibleLiveCategories.value.map { it.categoryId }.toSet() },
        allowedVodCategoryIds = { visibleVodCategories.value.map { it.categoryId }.toSet() },
        allowedSeriesCategoryIds = { visibleSeriesCategories.value.map { it.categoryId }.toSet() },
        blockedLiveCategoryIds = { blockedLiveCategoryIds.value },
        blockedVodCategoryIds = { blockedVodCategoryIds.value },
        blockedSeriesCategoryIds = { blockedSeriesCategoryIds.value },
        searchPrograms = { programDiscovery.search(it) }
    )

    val universalSearchQuery: MutableStateFlow<String> get() = universalSearch.searchQuery
    val universalSearchFilter: MutableStateFlow<SearchFilter> get() = universalSearch.searchFilter
    val isUniversalSearching: MutableStateFlow<Boolean> get() = universalSearch.isSearching
    val universalLiveResults: MutableStateFlow<List<LiveStream>> get() = universalSearch.liveResults
    val universalVodResults: MutableStateFlow<List<VodStream>> get() = universalSearch.vodResults
    val universalSeriesResults: MutableStateFlow<List<SeriesStream>> get() = universalSearch.seriesResults
    val universalProgramResults: MutableStateFlow<List<com.tivimax.player.ui.vm.ProgramResult>> get() = universalSearch.programResults
    val recentSearches: StateFlow<List<String>> get() = universalSearch.recentSearches

    fun setUniversalSearchQuery(query: String) = universalSearch.setQuery(query)
    fun setUniversalSearchFilter(filter: SearchFilter) = universalSearch.setFilter(filter)
    fun saveRecentSearch(query: String) = universalSearch.saveRecentSearch(query)
    fun removeRecentSearch(query: String) = universalSearch.removeRecentSearch(query)
    fun clearRecentSearches() = universalSearch.clearRecentSearches()

    // Mini-Player Canlı Önizleme (Dikey Önizleme)
    val activePreviewChannel = MutableStateFlow<LiveStream?>(null)
    val isMiniPlayerActive = MutableStateFlow(false)

    /** Oynatıcının ekran kilidi. Bölüm değişince ekran durumu baştan kurulduğu için burada tutulur; oynatıcıdan çıkınca sıfırlanır. */
    val playerControlsLocked = MutableStateFlow(false)

    // Aktif Dizi Bölümü (Binge-Watching & Otomatik Sonraki Bölüm Geçişi)
    val currentPlayingEpisode = MutableStateFlow<Pair<SeriesEpisode, String>?>(null)
    /** Oynatılan bölümün dizisi; "Devam et" kaydına yazılır. Bilinmiyorsa null. */
    private var currentEpisodeSeriesId: Int? = null
    /** "Devam et" kartından açılan bölüm için arkada süren dizi bilgisi isteği (dizi kimliği ve işi). */
    private var resumeInfoJob: Pair<Int, Job>? = null

    // Son İzlenen Önceki Canlı Kanal (Zapping Recall - Tek tuşla önceki kanala dönüş)
    val lastPlayedLiveChannel = MutableStateFlow<LiveStream?>(null)

    // G-054: Kanal geçişi ui/vm/ZapController.kt'ye taşındı; eski public adlar aynen ileri yönlendirilir.
    // Sonradan kurulan akışlar ve oynatma işlevleri lambda ile verilir (çağrı anında okunur).
    private val zapper = com.tivimax.player.ui.vm.ZapController(
        scope = viewModelScope,
        appContext = application,
        liveStreams = liveStreams,
        lastPlayedLiveChannel = lastPlayedLiveChannel,
        allLiveStreams = { allLiveStreams.value },
        allLiveStreamsRaw = { allLiveStreamsRaw.value?.streams.orEmpty() },
        blockedLiveCategoryIds = { liveContentFilter.value },
        isTvMode = { deviceMode.value == com.tivimax.player.util.DeviceMode.TV },
        showLiveTvTab = { setSelectedHomeTab(com.tivimax.player.ui.main.HomeTab.LIVE_TV) },
        playLiveChannel = { playLiveChannel(it) },
        scheduleTvZap = { scheduleTvZap(it) }
    )
    val zapperNumber: MutableStateFlow<String> get() = zapper.zapperNumber
    val isZapperActive: MutableStateFlow<Boolean> get() = zapper.isZapperActive
    val zapperMatchedChannel: MutableStateFlow<LiveStream?> get() = zapper.zapperMatchedChannel

    fun onNumericKeyPressed(digit: Int) = zapper.onNumericKeyPressed(digit)
    fun executeZapperSwitch() = zapper.executeZapperSwitch()
    fun dismissZapper() = zapper.dismissZapper()
    fun zapNextChannel(currentStreamId: Int): LiveStream? = zapper.zapNextChannel(currentStreamId)
    fun zapPreviousChannel(currentStreamId: Int): LiveStream? = zapper.zapPreviousChannel(currentStreamId)
    fun zapRecall(): LiveStream? = zapper.zapRecall()

    // Canlı TV Düzen Modu ("SHELF" = Raf Düzeni, "CLASSIC" = Klasik Düzen [Varsayılan])
    val liveLayoutMode: StateFlow<String> = preferences.liveLayoutModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences.LIVE_LAYOUT_CLASSIC)

    fun setLiveLayoutMode(mode: String) {
        viewModelScope.launch {
            preferences.setLiveLayoutMode(mode)
        }
    }

    /** TV'de film ve dizilerin tek düzeni; yalnız Ayarlar'dan değişir. */
    val tvCatalogLayout: StateFlow<String> = preferences.tvCatalogLayoutFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences.TV_CATALOG_GROUPS)

    fun setTvCatalogLayout(layout: String) {
        viewModelScope.launch { preferences.setTvCatalogLayout(layout) }
    }

    fun toggleLiveLayoutMode() {
        val current = liveLayoutMode.value
        val next = if (current == UserPreferences.LIVE_LAYOUT_SHELF) UserPreferences.LIVE_LAYOUT_CLASSIC else UserPreferences.LIVE_LAYOUT_SHELF
        setLiveLayoutMode(next)
    }

    // Tüm Canlı Kanallar (Raf Düzeni Kategorizasyonu ve Hızlı Erişim İçin)
    // G-052: Ham liste yalnızca "Bu kanal kilitli" kararı için tutulur; dışarıya süzülmüşü verilir.
    // allLiveStreamsRaw bu akışa bağlı olduğu için ondan önce tanımlanır.
    val playlistSyncState = MutableStateFlow(PlaylistSyncState())

    // Eşitleme sürerken tam kanal listesi her 2000 kayıtta bir yeniden okunmasın (zayıf TV kutularında takılma):
    // kanallar yazılırken son liste tutulur, bitince bir kez yenilenir.
    /**
     * Yayındaki listenin ait olduğu (kategori, arama). Kategori değişince eski liste yenisi okunana dek ekranda kalır;
     * konumu ve odağı geri veren ekranlar listenin gerçekten yeni seçime ait olmasını bununla bekler.
     */
    val liveStreamsKey = MutableStateFlow<Pair<String, String>?>(null)
    val vodStreamsKey = MutableStateFlow<Pair<String, String>?>(null)
    val seriesStreamsKey = MutableStateFlow<Pair<String, String>?>(null)

    private fun writingStep(step: Int): Flow<Boolean> =
        playlistSyncState.map { it.isSyncing && it.currentStepIndex == step }

    /** Kanallar yazılıyor mu? Kanal adımı tamamlanınca film adımı beklenmeden liste okunur. */
    private val liveWriting: Flow<Boolean> = playlistSyncState.map {
        it.isSyncing && it.currentStepIndex <= SYNC_STEP_LIVE &&
            it.steps.getOrNull(SYNC_STEP_LIVE - 1)?.status != SyncStepStatus.COMPLETED
    }

    /**
     * [db] veritabanının bütün kanalları; [streams] null ise henüz okunmadı (boş liste "kanal yok" demektir).
     * [blocked]: listenin süzüldüğü engel kümesi. Bilerek data class değil: binlerce kanal karşılaştırılmasın.
     */
    private class LiveSnapshot(val db: AppDatabase, val streams: List<LiveStream>?, val blocked: Set<String>? = null)

    private val allLiveStreamsRaw: StateFlow<LiveSnapshot?> = repository.activeDbFlow
        .flatMapLatest { db ->
            if (db == null) {
                flowOf(null)
            } else {
                db.liveDao().getAllStreams()
                    .map { rows -> rows.map { it.toModel() } }
                    .nullUntilRead(liveWriting)
                    .catch { e ->
                        // Veritabanı kapanırken okuma hata verebilir; akış yeni veritabanıyla sürer
                        Log.w("MainViewModel", "Kanal listesi okunamadı (${e.javaClass.simpleName})")
                        emit(emptyList())
                    }
                    .map { LiveSnapshot(db, it) }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Süzülmüş bütün kanallar. "Tüm kanallar" seçiliyken ekran listesi de budur; tablo ikinci kez okunmaz. */
    private val liveSnapshot: StateFlow<LiveSnapshot?> =
        combine(allLiveStreamsRaw, liveContentFilter) { snapshot, blocked ->
            val list = snapshot?.streams ?: return@combine snapshot
            LiveSnapshot(
                snapshot.db,
                if (blocked == null) emptyList() else AdultFilter.filterBlocked(list, blocked) { it.categoryId },
                blocked
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val allLiveStreams: StateFlow<List<LiveStream>> = liveSnapshot
        .map { it?.streams.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Program arama ve "Şimdi yayında" rafı. */
    val programDiscovery: com.tivimax.player.ui.vm.ProgramDiscoveryController = com.tivimax.player.ui.vm.ProgramDiscoveryController(
        scope = viewModelScope,
        repository = repository,
        favorites = favoriteLiveStreams,
        recents = recentChannels,
        allChannels = allLiveStreams,
        contentFilter = liveContentFilter
    )

    /**
     * [db] için süzülmüş bütün kanallar; henüz okunmadıysa null. Süzgeç değiştiğinde eski süzgeçle hazırlanmış
     * liste yayınlanmaz, yenisi beklenir: "süzgeç kapalıyken boş" hâli "kanal yok" sanılmasın.
     */
    private fun allLiveStreamsOf(db: AppDatabase): Flow<List<LiveStream>?> =
        combineTransform(liveSnapshot, liveContentFilter) { snapshot, blocked ->
            if (snapshot == null || snapshot.db !== db) return@combineTransform
            if (snapshot.streams == null || snapshot.blocked == blocked) emit(snapshot.streams)
        }

    // ===== G-081: Gruplarım (özel kanal grupları) ve kanal sıralama =====
    val liveChannelGroups: StateFlow<List<com.tivimax.player.data.preferences.LiveChannelGroup>> =
        preferences.liveChannelGroupsFlow
            .catch { e -> Log.w("MainViewModel", "Kanal grupları okunamadı", e); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Kanal kimliği → kanal. Kilitli kategoriler zaten süzülmüş listeden kurulur (ebeveyn kilidi korunur). */
    private val liveStreamIndex: StateFlow<Map<Int, LiveStream>> = liveChannelGroups
        .map { it.isNotEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { hasGroups ->
            // Dizin yalnız özel gruplar için kullanılır
            if (!hasGroups) flowOf(emptyMap()) else allLiveStreams.map { list ->
                val index = HashMap<Int, LiveStream>(list.size * 2)
                for (stream in list) {
                    if (!index.containsKey(stream.streamId)) index[stream.streamId] = stream
                }
                index as Map<Int, LiveStream>
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Grup kimliği → gruptaki görünür kanallar (kullanıcı sırasıyla). Artık olmayan kanallar sessizce düşer. */
    val liveGroupStreams: StateFlow<Map<String, List<LiveStream>>> =
        combine(liveChannelGroups, liveStreamIndex) { groups, index ->
            groups.associate { group ->
                group.id to group.channelIds.mapNotNull { id -> id.toIntOrNull()?.let { index[it] } }
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Kategori listelerinde gösterilecek grup satırları (kimlik "grp:<grup>"). */
    val liveGroupCategories: StateFlow<List<LiveCategory>> =
        combine(liveChannelGroups, liveGroupStreams) { groups, streams ->
            groups.map { group ->
                LiveCategory(
                    categoryId = com.tivimax.player.ui.live.groups.LiveGroups.categoryIdFor(group.id),
                    categoryName = group.name,
                    itemCount = streams[group.id]?.size ?: 0
                )
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun createLiveGroup(name: String, firstChannelId: Int? = null) {
        val clean = com.tivimax.player.ui.live.groups.LiveGroups.cleanName(name)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            preferences.updateLiveChannelGroups { groups ->
                groups + com.tivimax.player.data.preferences.LiveChannelGroup(
                    id = com.tivimax.player.ui.live.groups.LiveGroups.newGroupId(),
                    name = clean,
                    channelIds = listOfNotNull(firstChannelId?.toString())
                )
            }
            UserMessages.show(if (firstChannelId != null) "Grup oluşturuldu, kanal eklendi" else "Grup oluşturuldu")
        }
    }

    fun renameLiveGroup(groupId: String, name: String) {
        val clean = com.tivimax.player.ui.live.groups.LiveGroups.cleanName(name)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            preferences.updateLiveChannelGroups { groups ->
                groups.map { if (it.id == groupId) it.copy(name = clean) else it }
            }
        }
    }

    fun deleteLiveGroup(groupId: String) {
        if (selectedLiveCategory.value == com.tivimax.player.ui.live.groups.LiveGroups.categoryIdFor(groupId)) {
            loadLiveStreams("all")
        }
        viewModelScope.launch {
            preferences.updateLiveChannelGroups { groups -> groups.filterNot { it.id == groupId } }
        }
    }

    fun moveLiveGroup(groupId: String, delta: Int) {
        viewModelScope.launch {
            preferences.updateLiveChannelGroups { groups ->
                val index = groups.indexOfFirst { it.id == groupId }
                com.tivimax.player.ui.live.groups.LiveGroups.move(groups, index, delta)
            }
        }
    }

    /** Kanal gruptaysa çıkarır, değilse grubun sonuna ekler. */
    fun toggleChannelInLiveGroup(groupId: String, streamId: Int) {
        val id = streamId.toString()
        val group = liveChannelGroups.value.firstOrNull { it.id == groupId }
        val willRemove = group?.channelIds?.contains(id) == true
        viewModelScope.launch {
            preferences.updateLiveChannelGroups { groups ->
                groups.map { g ->
                    if (g.id != groupId) g
                    else if (g.channelIds.contains(id)) g.copy(channelIds = g.channelIds - id)
                    else g.copy(channelIds = g.channelIds + id)
                }
            }
            if (group != null) {
                UserMessages.show(if (willRemove) "Gruptan çıkarıldı" else "${group.name} grubuna eklendi")
            }
        }
    }

    /**
     * Favoriler ya da özel grup içinde ekranda görünen kanalların yeni sırasını kaydeder.
     * Görünmeyen (kilitli) kanallar yerinde kalır. Sunucu kategorilerinde bir şey yapmaz.
     */
    fun saveLiveChannelOrder(categoryId: String, orderedStreamIds: List<Int>) {
        val visible = orderedStreamIds.map { it.toString() }
        viewModelScope.launch {
            if (categoryId == com.tivimax.player.ui.live.groups.LiveGroups.FAVORITES) {
                val favorites = favoriteLiveIds.value
                val saved = preferences.favoriteLiveOrderFlow.first()
                val savedSet = saved.toHashSet()
                val full = saved.filter { it in favorites } + favorites.filter { it !in savedSet }
                preferences.setFavoriteLiveOrder(
                    com.tivimax.player.ui.live.groups.LiveGroups.mergeVisibleOrder(full, visible)
                )
            } else {
                val groupId = com.tivimax.player.ui.live.groups.LiveGroups.groupIdOf(categoryId) ?: return@launch
                preferences.updateLiveChannelGroups { groups ->
                    groups.map { g ->
                        if (g.id == groupId) {
                            g.copy(channelIds = com.tivimax.player.ui.live.groups.LiveGroups.mergeVisibleOrder(g.channelIds, visible))
                        } else g
                    }
                }
            }
        }
    }
    // ===== G-081 sonu =====

    // Canlı TV Liste Görünüm Modu ("COMPACT" = Kompakt Liste, "GRID" = Izgara, "DETAILED" = Detaylı [Varsayılan])
    val liveViewMode: StateFlow<String> = preferences.liveViewModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences.LIVE_VIEW_DETAILED)

    fun setLiveViewMode(mode: String) {
        viewModelScope.launch {
            preferences.setLiveViewMode(mode)
        }
    }

    // Dikey Kategori Navigasyon Modu ("CHIPS" = Yatay Çipler & Tam Genişlik, "SIDEBAR" = Klasik Sol Panel, "DROPDOWN" = Kompakt Menü)
    val portraitCategoryNavStyle: StateFlow<String> = preferences.portraitCategoryNavStyleFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences.PORTRAIT_CAT_NAV_DROPDOWN)

    fun setPortraitCategoryNavStyle(style: String) {
        viewModelScope.launch {
            preferences.setPortraitCategoryNavStyle(style)
        }
    }

    fun togglePortraitCategoryNavStyle() {
        val current = portraitCategoryNavStyle.value
        val next = when (current) {
            UserPreferences.PORTRAIT_CAT_NAV_CHIPS -> UserPreferences.PORTRAIT_CAT_NAV_SIDEBAR
            UserPreferences.PORTRAIT_CAT_NAV_SIDEBAR -> UserPreferences.PORTRAIT_CAT_NAV_DROPDOWN
            else -> UserPreferences.PORTRAIT_CAT_NAV_CHIPS
        }
        setPortraitCategoryNavStyle(next)
    }

    // Canlı TV Sekmesine Tekrar Tıklanınca En Üste Kaydırma Olayı
    val scrollToTopLiveEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun triggerLiveScrollToTop() {
        scrollToTopLiveEvent.tryEmit(Unit)
    }

    // G-054: Hesap bilgisi, içerik sayıları ve hız testi ui/vm/AccountController.kt'ye taşındı.
    private val account = com.tivimax.player.ui.vm.AccountController(
        scope = viewModelScope,
        repository = repository,
        preferences = preferences,
        playlistRepository = playlistRepository,
        userInfo = userInfo
    )
    val speedTestResult: MutableStateFlow<String?> get() = account.speedTestResult
    val isTestingSpeed: MutableStateFlow<Boolean> get() = account.isTestingSpeed
    val accountContentCounts: StateFlow<Triple<Int, Int, Int>?> get() = account.accountContentCounts
    val accountRefreshing: StateFlow<Boolean> get() = account.accountRefreshing

    fun loadAccountContentCounts() = account.loadAccountContentCounts()
    fun refreshAccountInfo(
        silent: Boolean = false,
        onResult: ((success: Boolean, message: String) -> Unit)? = null
    ) = account.refreshAccountInfo(silent, onResult)
    fun runSpeedTest() = account.runSpeedTest()

    val streamFormat = preferences.streamFormatFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "TS")

    // Sıralama Tercihleri (varsayılan: sunucu sırası)
    val liveSortOption = preferences.liveSortFlow.map {
        try { SortOption.valueOf(it) } catch (e: Exception) { SortOption.DEFAULT }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SortOption.DEFAULT)

    val vodSortOption = preferences.vodSortFlow.map {
        try { SortOption.valueOf(it) } catch (e: Exception) { SortOption.DEFAULT }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SortOption.DEFAULT)

    val seriesSortOption = preferences.seriesSortFlow.map {
        try { SortOption.valueOf(it) } catch (e: Exception) { SortOption.DEFAULT }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SortOption.DEFAULT)

    val autoSyncLive = preferences.autoSyncLiveFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val autoPipEnabled = preferences.autoPipFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val vodBufferSeconds = preferences.vodBufferSecondsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, 180)
    val liveBufferSeconds = preferences.liveBufferSecondsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, 2)
    val videoQuality = preferences.maxVideoHeightFlow.map { VideoQuality.fromHeight(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, VideoQuality.AUTO)
    val decoderMode = preferences.decoderModeFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "HARDWARE")
    val watchProgressMap = preferences.watchProgressMapFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** G-030: Ana ekran "Kaldığın Yerden Devam Et" — sadece bu listede gerçekten bulunan ve engellenmemiş filmler. */
    val continueWatchingMovies: StateFlow<List<Pair<WatchProgress, VodStream>>> =
        combine(
            watchProgressMap.map { map ->
                map.values
                    .filter { it.positionMs > 10_000L && !it.isWatched }
                    .sortedByDescending { it.timestamp }
                    // Kayıtların çoğu dizi bölümü olabilir; dar sınır filmleri raftan düşürür
                    .take(200)
            },
            vodContentFilter
        ) { progressList, blocked -> progressList to blocked }
            .flatMapLatest { (progressList, blocked) ->
                if (blocked == null || progressList.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    repository.getVodStreamsByIdsFlow(progressList.map { it.streamId })
                        .map { movies ->
                            val filtered = AdultFilter.filterBlocked(movies, blocked) { it.categoryId }
                            val byId = filtered.associateBy { it.streamId }
                            progressList.mapNotNull { p -> byId[p.streamId]?.let { p to it } }.take(10)
                        }
                }
            }
            .flowOn(Dispatchers.Default)
            .survivingDatabaseClose()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Ana ekran "Devam et" rafındaki dizi bölümleri; dizi adı, kapağı ve kategorisi veritabanından gelir. */
    val continueWatchingEpisodes: StateFlow<List<Triple<WatchProgress, EpisodeRef, SeriesStream>>> =
        combine(preferences.episodeRefsFlow, seriesContentFilter) { refs, blocked -> refs to blocked }
            .flatMapLatest { (refs, blocked) ->
                if (blocked == null || refs.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(
                        repository.getSeriesStreamsByIdsFlow(refs.values.map { it.seriesId }),
                        watchProgressMap
                    ) { series, progress -> continueEpisodes(progress, refs, series, blocked).take(10) }
                }
            }
            .flowOn(Dispatchers.Default)
            .survivingDatabaseClose()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val isInPipMode = MutableStateFlow(false)

    // Altyazı Özelleştirme ("ORTA", "BEYAZ", gecikme ms)
    val subtitleSize = preferences.subtitleSizeFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "ORTA")
    val subtitleColor = preferences.subtitleColorFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "BEYAZ")
    val subtitleDelayMs = preferences.subtitleDelayMsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    // Varsayılan Dil Tercihleri ve Oynatıcı Motoru
    val defaultAudioLang = preferences.defaultAudioLangFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "tr")
    val defaultSubtitleLang = preferences.defaultSubtitleLangFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "tr")
    val playerEngine = preferences.playerEngineFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "EXOPLAYER")

    // Otomatik Kare Hızı ve Açılışta Son Kanal
    val autoFrameRate = preferences.autoFrameRateFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    /** Hafif kip: zayıf cihazlarda kare hızı eşleme, donmuş görüntü denetimi, çoklu ekran, animasyonlar ve detay ön yüklemesi kapanır. */
    val lightMode = preferences.lightModeFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val keySound = preferences.keySoundFlow.stateIn(viewModelScope, SharingStarted.Eagerly, KeySoundMode.OFF)
    /** Bölüm bitince sonrakine kendiliğinden geçilsin mi? */
    val autoNextEpisode = preferences.autoNextEpisodeFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val controlsTimeout = preferences.controlsTimeoutFlow.stateIn(viewModelScope, SharingStarted.Eagerly, ControlsTimeout.NORMAL)
    /** Yayın tam ekranken kumanda tuşlarının yaptığı işler. */
    val tvRemoteMap = preferences.tvRemoteMapFlow.map { TvRemoteMap.decode(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TvRemoteMap())

    fun setTvRemoteMap(map: TvRemoteMap) {
        viewModelScope.launch { preferences.setTvRemoteMap(map.encode()) }
    }

    val autoStartLastChannel = preferences.autoStartLastChannelFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Uygulama Tema Ayarı
    val appTheme = preferences.appThemeFlow.stateIn(viewModelScope, SharingStarted.Eagerly, "MIDNIGHT")

    // G-054: Kısa EPG önbelleği ui/vm/EpgCache.kt'ye taşındı; eski public adlar aynen ileri yönlendirilir.
    private val epgCache = com.tivimax.player.ui.vm.EpgCache(viewModelScope, repository)

    // G-034: Izgara/şerit kaydırma konumları (detaydan dönünce aynı yere dönmek için); liste değişince sıfırlanır.
    val catalogPositions = com.tivimax.player.ui.vm.CatalogPositionStore()
    val catalogFilters = com.tivimax.player.ui.catalog.CatalogFilterStore()

    // G-060: Toplu program rehberi (XMLTV) arka planda indirilir; arayüzü bekletmez, aynı anda tek indirme.
    private val epgRepository = com.tivimax.player.data.epg.EpgRepository(application, repository, preferences)
    val epgDownloadEnabled = preferences.epgDownloadEnabledFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private var epgJob: Job? = null
    private var epgJobPlaylistId: String? = null
    private var lastEpgCheckMs = 0L

    /** [userRequested]: kullanıcı güncelleme istedi; son başarısız denemenin ardından beklenmez. */
    private fun scheduleEpgSync(userRequested: Boolean = false) {
        val previous = epgJob
        val previousPlaylistId = epgJobPlaylistId
        lastEpgCheckMs = SystemClock.elapsedRealtime()
        epgJob = viewModelScope.launch(Dispatchers.IO) {
            val active = playlistRepository.getActivePlaylist()
            if (previous?.isActive == true) {
                // Aynı listenin rehberi zaten iniyorsa beklenir; başka listeninki bırakılır, yenisi atlanmaz
                if (previousPlaylistId != active?.id) previous.cancel()
                previous.join()
            }
            epgJobPlaylistId = active?.id
            // G-082: M3U listede rehber yalnız harici adresle iner; adres yoksa rehber yok (sessiz)
            val xmltvUrl = if (active?.isM3u == true) active.epgUrl.ifBlank { return@launch } else null
            // Yeni rehber yazıldıysa ekrandaki kanalların bilgisi veritabanından tazelenir
            if (epgRepository.syncIfNeeded(xmltvUrl = xmltvUrl, ignoreFailure = userRequested)) epgCache.refreshFromDatabase()
        }
    }

    /** Uygulama günlerce açık kalırsa rehber eskimesin; zamanı gelip gelmediğine EpgRepository karar verir. */
    private fun refreshEpgIfStale() {
        if (!_isLoggedIn.value || isDemoMode || syncJob?.isActive == true || _isSwitchingPlaylist.value) return
        if (!com.tivimax.player.data.reminder.ReminderEvents.isForeground || isWatchingFullscreen()) return
        if (SystemClock.elapsedRealtime() - lastEpgCheckMs < EPG_CHECK_INTERVAL_MS) return
        scheduleEpgSync()
    }

    private fun isWatchingFullscreen(): Boolean = _isVideoFullscreen.value && playerManager.isPlaying.value

    fun setEpgDownloadEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setEpgDownloadEnabled(enabled)
            if (enabled) scheduleEpgSync(userRequested = true)
        }
    }
    val epgSummaryMap: MutableStateFlow<Map<Int, EpgProgram>> get() = epgCache.epgSummaryMap
    val epgProgramsMap: MutableStateFlow<Map<Int, List<EpgProgram>>> get() = epgCache.epgProgramsMap

    fun setVodBufferSeconds(seconds: Int) {
        viewModelScope.launch {
            preferences.setVodBufferSeconds(seconds)
            playerManager.setVodBufferSeconds(seconds)
        }
    }

    fun setLiveBufferSeconds(seconds: Int) {
        viewModelScope.launch {
            preferences.setLiveBufferSeconds(seconds)
            playerManager.setLiveBufferSeconds(seconds)
        }
    }

    fun setVideoQuality(quality: VideoQuality) {
        playerManager.setVideoQuality(quality)
        viewModelScope.launch { preferences.setMaxVideoHeight(quality.maxHeight) }
    }

    fun setDecoderMode(mode: String) {
        viewModelScope.launch {
            preferences.setDecoderMode(mode)
            playerManager.setDecoderMode(mode)
        }
    }

    // G-043: Canlı yayın biçimi ("TS" = Standart, "HLS"). Sonraki açılan kanalda geçerli olur.
    fun setStreamFormat(format: String) {
        val safe = if (format == "HLS") "HLS" else "TS"
        viewModelScope.launch {
            preferences.setStreamFormat(safe)
        }
    }

    fun setSubtitleSize(size: String) {
        viewModelScope.launch {
            preferences.setSubtitleSize(size)
        }
    }

    fun setSubtitleColor(color: String) {
        viewModelScope.launch {
            preferences.setSubtitleColor(color)
        }
    }

    fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(0L, 5000L)
        viewModelScope.launch {
            preferences.setSubtitleDelayMs(clamped)
            playerManager.setSubtitleDelay(clamped)
        }
    }

    fun loadEpgSummary(streamId: Int) = epgCache.loadEpgSummary(streamId)
    fun loadEpgSummariesBatch(streamIds: List<Int>) = epgCache.loadEpgSummariesBatch(streamIds)

    init {
        repository.cleanupSyncTempFiles()
        playerManager.onVodAuthErrorCallback = { httpCode ->
            vodPrewarmer.onPlaybackAuthError(httpCode)
        }
        playerManager.onVodPlaybackSuccessCallback = {
            vodPrewarmer.onPlaybackSuccess()
        }

        viewModelScope.launch {
            preferences.autoSyncLiveFlow.collect {
                playerManager.setAutoSyncLive(it)
            }
        }

        viewModelScope.launch {
            preferences.vodBufferSecondsFlow.collect {
                playerManager.setVodBufferSeconds(it)
            }
        }

        viewModelScope.launch {
            preferences.liveBufferSecondsFlow.collect {
                playerManager.setLiveBufferSeconds(it)
            }
        }

        viewModelScope.launch {
            preferences.maxVideoHeightFlow.collect {
                playerManager.setVideoQuality(VideoQuality.fromHeight(it))
            }
        }

        viewModelScope.launch {
            preferences.decoderModeFlow.collect {
                playerManager.setDecoderMode(it)
            }
        }

        viewModelScope.launch {
            combine(preferences.defaultAudioLangFlow, preferences.defaultSubtitleLangFlow) { audio, sub ->
                Pair(audio, sub)
            }
                // G-045: Sadece dil ayarı gerçekten değişince uygula. (Başka bir ayar kaydedilince — ör. 15 sn'de bir
                // izleme konumu — tekrar uygulanıp kullanıcının kapattığı altyazıyı geri açıyordu.)
                .distinctUntilChanged()
                .collect { (audio, sub) ->
                playerManager.setDefaultTrackLanguages(audio, sub)
            }
        }

        viewModelScope.launch {
            preferences.autoFrameRateFlow.collect {
                playerManager.setAutoFrameRateEnabled(it)
            }
        }
        viewModelScope.launch {
            preferences.lightModeFlow.collect {
                playerManager.setLightModeEnabled(it)
            }
        }

        viewModelScope.launch {
            preferences.subtitleDelayMsFlow.collect {
                playerManager.setSubtitleDelay(it)
            }
        }

        viewModelScope.launch {
            preferences.aspectRatioFlow
                .distinctUntilChanged()
                .collect { ratio ->
                    val mode = when (ratio.uppercase(Locale.ROOT)) {
                        "FILL" -> AspectRatioMode.FILL
                        "ZOOM" -> AspectRatioMode.ZOOM
                        "16:9", "RATIO_16_9" -> AspectRatioMode.RATIO_16_9
                        "4:3", "RATIO_4_3" -> AspectRatioMode.RATIO_4_3
                        else -> AspectRatioMode.FIT
                    }
                    playerManager.setAspectRatio(mode)
                }
        }

        // Kilit ya da gizli kategori değişince arama sonuçları yeniden süzülür
        viewModelScope.launch {
            combine(blockedLiveCategoryIds, blockedVodCategoryIds, blockedSeriesCategoryIds) { live, vod, series ->
                Triple(live, vod, series)
            }
                .distinctUntilChanged()
                .drop(1)
                .collect { (live, vod, series) -> universalSearch.onBlockedCategoriesChanged(live, vod, series) }
        }
        viewModelScope.launch {
            activeProfile.map { it.id }.distinctUntilChanged().drop(1).collect {
                setUniversalSearchQuery("")
                // Özel gruplar profile bağlıdır: önceki profilin grubu seçili kalırsa liste boş görünür
                if (com.tivimax.player.ui.live.groups.LiveGroups.isGroupCategory(selectedLiveCategory.value)) loadLiveStreams("all")
            }
        }
        // Önizlenen kanalın kategorisi engellenirse önizleme durur. Tam ekran izlemeye dokunulmaz;
        // tam ekrandan çıkılınca engelli kanalın önizlemesi de durur.
        viewModelScope.launch {
            combine(blockedLiveCategoryIds, _isVideoFullscreen, _currentScreen) { blocked, fullscreen, screen ->
                Triple(blocked, fullscreen, screen)
            }.collect { (blocked, fullscreen, screen) ->
                val preview = activePreviewChannel.value ?: return@collect
                if (preview.categoryId !in blocked) return@collect
                if (fullscreen || screen is Screen.Player) return@collect
                detachMiniPlayer()
            }
        }

        // Reaktif Room DB Akışları (Arama & Kategori & Sıralama Değişimlerinde SQL Index Tabanlı Anlık Filtreleme)
        // Debounce yalnızca arama metnine uygulanır; kategori veya sıralama geçişleri anlıktır.
        viewModelScope.launch {
            // G-057: Açılışta Canlı kategorileri yüklenmeden içerik gösterme (+18 anlık görünmesin);
            // en fazla 2 sn beklenir, yalnız ilk açılışta bir kez (collectLatest dışında).
            kotlinx.coroutines.withTimeoutOrNull(2_000L) { liveCategories.first { it.isNotEmpty() } }
            val categoryGate = CategoryGate(liveCategories) { liveStreams.value = emptyList() }
            val debouncedLiveQuery = liveSearchQuery.debounce { if (it.isBlank()) 0L else 300L }
            combine(selectedLiveCategory, debouncedLiveQuery, liveSortOption, repository.activeDbFlow, sessionEpoch) { cat, q, sort, db, epoch ->
                Triple(Triple(cat, q, sort), db, epoch)
            }
            .collectLatest { (selection, db, epoch) ->
                val (cat, q, sort) = selection
                // Liste değişince de aynı bekleme (bkz. CategoryGate)
                categoryGate.await(epoch, db)
                if (db == null) return@collectLatest // Veritabanı açılmadan "liste hazır, boş" denmesin
                val filterCat = if (cat == "all") null else cat
                // G-081: Özel grup seçiliyse liste grubun kendi sırasıdır (kilit süzgeci grup listesinde uygulanmış).
                val groupId = com.tivimax.player.ui.live.groups.LiveGroups.groupIdOf(cat)
                // Favoriler ve son izlenenler ekranda kendi listelerinden gelir; onlar için tablo ayrıca okunmaz
                val usesAllChannels = cat == "favorites" || cat == "recents" || (cat == "all" && sort == SortOption.DEFAULT)
                val sourceFlow: Flow<List<LiveStream>?> = if (groupId != null) {
                    liveGroupStreams.map { groups ->
                        val list = groups[groupId].orEmpty()
                        if (q.isBlank()) list else list.filter { TurkishStringNormalizer.matches(it.name, q) }
                    }
                } else if (q.isNotBlank()) {
                    // Arama bütün kanallarda, bellekteki süzülmüş listede yapılır ("ışık" yazınca "IŞIK" da bulunur)
                    allLiveStreams.map { list -> LiveChannelSearch.search(list, q, sort) }
                } else if (usesAllChannels) {
                    allLiveStreamsOf(db)
                } else combine(
                    repository.getLiveStreamsFilteredFlow(filterCat, q, sort.name).holdWhile(writingStep(SYNC_STEP_LIVE)),
                    liveContentFilter
                ) { list, blocked ->
                    if (blocked == null) emptyList() else AdultFilter.filterBlocked(list, blocked) { it.categoryId }
                }
                sourceFlow
                    // Yazma ve eski listeyle karşılaştırma da arka planda yapılır; büyük listede ekran takılmaz
                    .onEach { streams ->
                        // Eski oturumun geç gelen boş listesi "liste hazır" anahtarını geri yazmasın
                        if (sessionEpoch.value != epoch) return@onEach
                        if (streams == null) {
                            // İlk kurulumda kanallar yazılıyor: liste okunana dek "kanal yok" görünmesin
                            if (liveStreams.value.isEmpty()) liveStreamsKey.value = null
                            return@onEach
                        }
                        liveStreams.value = streams
                        liveStreamsKey.value = cat to q
                        if (streams.isNotEmpty()) liveLoading.value = false
                    }
                    .flowOn(Dispatchers.Default)
                    .catch { e ->
                        Log.w("MainViewModel", "Live streams filtered flow error", e)
                        if (sessionEpoch.value == epoch) liveStreamsKey.value = cat to q
                    }
                    .collect()
            }
        }

        viewModelScope.launch {
            while (true) {
                // Büyük listede bütün filmler, Filmler ekranı ilk açılana dek belleğe alınmaz
                vodStreams.subscriptionCount.first { it > 0 }
                // Ekran doğrudan aramayla açıldıysa ilk sonuç gelene dek "bulunamadı" yerine yükleniyor görünür
                if (vodSearchQuery.value.isNotBlank()) {
                    vodLoading.value = true
                    viewModelScope.launch {
                        vodStreamsKey.first { it != null }
                        vodLoading.value = false
                    }
                }
                // G-057: Açılışta Film kategorileri yüklenmeden içerik gösterme (+18 anlık görünmesin);
                // en fazla 2 sn beklenir, yalnız ilk açılışta bir kez (collectLatest dışında).
                kotlinx.coroutines.withTimeoutOrNull(2_000L) { vodCategories.first { it.isNotEmpty() } }
                val categoryGate = CategoryGate(vodCategories) { vodStreams.value = emptyList() }
                val debouncedVodQuery = vodSearchQuery.debounce { if (it.isBlank()) 0L else 300L }
                val loader = launch {
                    combine(selectedVodCategory, debouncedVodQuery, vodSortOption, repository.activeDbFlow, sessionEpoch) { cat, q, sort, db, epoch ->
                        Triple(Triple(cat, q, sort), db, epoch)
                    }
                    .collectLatest { (selection, db, epoch) ->
                        val (cat, q, sort) = selection
                        // Liste değişince de aynı bekleme (bkz. CategoryGate)
                        categoryGate.await(epoch, db)
                        if (db == null) return@collectLatest // Veritabanı açılmadan "liste hazır, boş" denmesin
                        val filterCat = if (q.isNotBlank() || cat == "all") null else cat
                        val source = if (q.isBlank() && CatalogGroups.isGroup(cat)) {
                            movieGroup(cat).holdWhile(writingStep(SYNC_STEP_VOD))
                        } else combine(
                            repository.getVodStreamsFilteredFlow(filterCat, q, sort.name).holdWhile(writingStep(SYNC_STEP_VOD)),
                            vodContentFilter
                        ) { list, blocked ->
                            if (blocked == null) emptyList() else AdultFilter.filterBlocked(list, blocked) { it.categoryId }
                        }
                        source
                            // Yazma ve eski listeyle karşılaştırma da arka planda yapılır; büyük listede ekran takılmaz
                            .onEach { streams ->
                                if (sessionEpoch.value != epoch) return@onEach
                                vodStreams.value = streams
                                vodStreamsKey.value = cat to q
                                if (streams.isNotEmpty()) vodLoading.value = false
                            }
                            .flowOn(Dispatchers.Default)
                            .catch { e ->
                                Log.w("MainViewModel", "Vod streams filtered flow error", e)
                                if (sessionEpoch.value == epoch) vodStreamsKey.value = cat to q
                            }
                            .collect()
                    }
                }
                // Ekran bırakılınca liste bellekte kalmaz ve güncellemelerde boşuna okunmaz; dönüşte ilk açılıştaki gibi yüklenir
                awaitCatalogLeft(vodStreams.subscriptionCount, HomeTab.MOVIES)
                loader.cancelAndJoin()
                vodStreamsKey.value = null
                vodStreams.value = emptyList()
                com.tivimax.player.ui.vod.releaseVodShelfData()
            }
        }

        viewModelScope.launch {
            while (true) {
                // Büyük listede bütün diziler, Diziler ekranı ilk açılana dek belleğe alınmaz
                seriesStreams.subscriptionCount.first { it > 0 }
                // Ekran doğrudan aramayla açıldıysa ilk sonuç gelene dek "bulunamadı" yerine yükleniyor görünür
                if (seriesSearchQuery.value.isNotBlank()) {
                    seriesLoading.value = true
                    viewModelScope.launch {
                        seriesStreamsKey.first { it != null }
                        seriesLoading.value = false
                    }
                }
                // G-057: Açılışta Dizi kategorileri yüklenmeden içerik gösterme (+18 anlık görünmesin);
                // en fazla 2 sn beklenir, yalnız ilk açılışta bir kez (collectLatest dışında).
                kotlinx.coroutines.withTimeoutOrNull(2_000L) { seriesCategories.first { it.isNotEmpty() } }
                val categoryGate = CategoryGate(seriesCategories) { seriesStreams.value = emptyList() }
                val debouncedSeriesQuery = seriesSearchQuery.debounce { if (it.isBlank()) 0L else 300L }
                val loader = launch {
                    combine(selectedSeriesCategory, debouncedSeriesQuery, seriesSortOption, repository.activeDbFlow, sessionEpoch) { cat, q, sort, db, epoch ->
                        Triple(Triple(cat, q, sort), db, epoch)
                    }
                    .collectLatest { (selection, db, epoch) ->
                        val (cat, q, sort) = selection
                        // Liste değişince de aynı bekleme (bkz. CategoryGate)
                        categoryGate.await(epoch, db)
                        if (db == null) return@collectLatest // Veritabanı açılmadan "liste hazır, boş" denmesin
                        val filterCat = if (q.isNotBlank() || cat == "all") null else cat
                        val source = if (q.isBlank() && CatalogGroups.isGroup(cat)) {
                            seriesGroup(cat).holdWhile(writingStep(SYNC_STEP_SERIES))
                        } else combine(
                            repository.getSeriesStreamsFilteredFlow(filterCat, q, sort.name).holdWhile(writingStep(SYNC_STEP_SERIES)),
                            seriesContentFilter
                        ) { list, blocked ->
                            if (blocked == null) emptyList() else AdultFilter.filterBlocked(list, blocked) { it.categoryId }
                        }
                        source
                            // Yazma ve eski listeyle karşılaştırma da arka planda yapılır; büyük listede ekran takılmaz
                            .onEach { streams ->
                                if (sessionEpoch.value != epoch) return@onEach
                                seriesStreams.value = streams
                                seriesStreamsKey.value = cat to q
                                if (streams.isNotEmpty()) seriesLoading.value = false
                            }
                            .flowOn(Dispatchers.Default)
                            .catch { e ->
                                Log.w("MainViewModel", "Series streams filtered flow error", e)
                                if (sessionEpoch.value == epoch) seriesStreamsKey.value = cat to q
                            }
                            .collect()
                    }
                }
                // Ekran bırakılınca liste bellekte kalmaz ve güncellemelerde boşuna okunmaz; dönüşte ilk açılıştaki gibi yüklenir
                awaitCatalogLeft(seriesStreams.subscriptionCount, HomeTab.SERIES)
                loader.cancelAndJoin()
                seriesStreamsKey.value = null
                seriesStreams.value = emptyList()
                com.tivimax.player.ui.catalog.releaseSeriesShelfData()
            }
        }

        // Cihaz Modu Değişikliklerini Dinle
        viewModelScope.launch {
            preferences.deviceModeFlow.collect { saved ->
                if (saved != null) {
                    _deviceMode.value = saved
                    // G-036: Açılışta bir an yanlış düzen gelmesin diye hızlı kopyayı eşitle
                    if (OrientationManager.getFastCachedDeviceMode(getApplication()) != saved) {
                        OrientationManager.saveFastCache(getApplication(), saved)
                    }
                }
            }
        }

        // Başlangıç Ekranı: Cihaz Modu Seçilmemişse "Cihazını Seç" ekranına git
        viewModelScope.launch {
            val isModeSet = preferences.isDeviceModeSetFlow.first()
            if (!isModeSet) {
                navigateTo(Screen.DeviceModeSetup, addToBackStack = false)
                return@launch
            }

            checkUserLoginAndNavigate()
        }

        // Kaydedilmiş son izlenen canlı kanalları aktif veritabanı ve tercihlere göre reaktif yükle (Son 20 Kanal).
        // Veritabanından okuma süzgeci beklemez, yayınlama bekler: TV açılışta son izlenen kanalı bu listeden seçer.
        viewModelScope.launch {
            val recentGson = Gson()
            val listIntType = object : TypeToken<List<Int>>() {}.type
            combine(
                repository.activeDbFlow,
                preferences.recentLiveChannelsFlow.distinctUntilChanged()
            ) { db, json ->
                db to json
            }
                .mapLatest { (db, json) ->
                    if (db == null) return@mapLatest emptyList<LiveStream>()
                    val ids: List<Int> = try {
                        recentGson.fromJson<List<Int>>(json, listIntType) ?: emptyList()
                    } catch (e: Exception) {
                        Log.w("MainViewModel", "Recent live channels parse failed (${e.javaClass.simpleName})")
                        emptyList()
                    }
                    if (ids.isEmpty()) return@mapLatest emptyList<LiveStream>()
                    try {
                        withContext(Dispatchers.IO) {
                            val dao = db.liveDao()
                            ids.distinct().take(20).mapNotNull { id ->
                                dao.getStreamById(id)?.toModel()
                            }
                        }
                    } catch (e: Exception) {
                        // Veritabanı kapanırken okuma yarıda kalabilir; akış yeni veritabanıyla sürsün
                        if (e is CancellationException) throw e
                        Log.w("MainViewModel", "Recent live channels read failed (${e.javaClass.simpleName})")
                        emptyList()
                    }
                }
                .flowOn(Dispatchers.Default)
                .catch { e -> Log.w("MainViewModel", "Recent live channels flow error", e) }
                // Süzme ana iş parçacığında, süzgeç değiştiği anda yapılır: kategoriler gelince bu liste
                // kanal listesinden önce hazır olur
                .combine(liveContentFilter) { streams, blocked ->
                    if (blocked == null) emptyList() else AdultFilter.filterBlocked(streams, blocked) { it.categoryId }
                }
                .collect { list ->
                    recentChannels.value = list
                }
        }

        // Arka planda sessizce yeni sürüm kontrolü yap
        viewModelScope.launch(Dispatchers.IO) {
            delay(3500L)
            autoUpdateManager.checkForUpdate(isManual = false, scope = viewModelScope)
        }
    }

    /**
     * Film ya da dizi ekranı [CATALOG_RELEASE_MS] boyunca kapalı kalana dek bekler. Detay ve oynatıcı bölümün üstünde
     * açıldığı için bölüm seçili kaldıkça liste bırakılmaz: dönüşte afiş, konum ve kumanda odağı yerinde bulunur.
     */
    private suspend fun awaitCatalogLeft(subscribers: StateFlow<Int>, tab: HomeTab) {
        combine(subscribers, selectedHomeTab) { count, selected -> count == 0 && selected != tab }
            .distinctUntilChanged()
            .mapLatest { isLeft ->
                if (isLeft) delay(CATALOG_RELEASE_MS)
                isLeft
            }
            .first { it }
    }

    fun checkForUpdates(isManual: Boolean = true) {
        autoUpdateManager.checkForUpdate(isManual = isManual, scope = viewModelScope)
    }

    fun downloadAndInstallUpdate(info: com.tivimax.player.data.update.UpdateInfo) {
        autoUpdateManager.downloadAndInstall(info, scope = viewModelScope)
    }

    fun dismissUpdate() {
        autoUpdateManager.dismissUpdate()
    }

    fun snoozeUpdate(info: com.tivimax.player.data.update.UpdateInfo, hours: Int = 24) {
        autoUpdateManager.snoozeUpdate(info, hours, viewModelScope)
    }

    fun saveWatchProgress(streamId: Int, positionMs: Long, durationMs: Long) {
        // G-061: Geri izleme geçici içeriktir; izleme ilerlemesine yazılmaz.
        if (catchupSession.value?.channel?.streamId == streamId) return
        viewModelScope.launch(Dispatchers.IO) {
            preferences.saveWatchProgress(streamId, positionMs, durationMs)
            publishWatchNext(streamId, positionMs, durationMs) // G-080
        }
    }

    /**
     * G-080: Elle izlendi işareti. watched = true ise izlendi yapılır, false ise ilerleme kaydı silinir.
     * Her iki durumda da içerik TV "Sıradaki" satırından kaldırılır. watchProgressMap akışı sayesinde
     * bölüm satırları ve ana ekrandaki "Devam et" rafı anında güncellenir.
     */
    fun setWatched(id: Int, watched: Boolean, durationMs: Long = 0L, isEpisode: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (watched) preferences.markWatched(id, durationMs) else preferences.clearWatched(id)
            watchNext.remove(
                if (isEpisode) com.tivimax.player.tv.WatchNextPublisher.episodeId(id.toString())
                else com.tivimax.player.tv.WatchNextPublisher.vodId(id)
            )
        }
    }

    /** G-080: Bir sezonun bütün bölümlerini izlendi / izlenmedi yapar. */
    fun setEpisodesWatched(episodes: List<SeriesEpisode>, watched: Boolean) {
        val progressNow = watchProgressMap.value
        viewModelScope.launch(Dispatchers.IO) {
            val known = episodes.mapNotNull { episode -> episode.id.toIntOrNull()?.let { it to episode } }
            if (watched) {
                preferences.markWatchedAll(
                    known.associate { (id, episode) ->
                        id to (progressNow[episode.id]?.durationMs?.takeIf { it > 0L }
                            ?: episode.info?.durationSecs?.takeIf { it > 0L }?.times(1000L)
                            ?: 0L)
                    }
                )
            } else {
                preferences.clearWatchedAll(known.map { it.first })
            }
            known.forEach { (_, episode) ->
                watchNext.remove(com.tivimax.player.tv.WatchNextPublisher.episodeId(episode.id))
            }
        }
    }

    // ============================================================================
    // G-080: Android TV ana ekranı "Sıradaki" (Watch Next). Telefonda hiçbir şey yapmaz.
    // ============================================================================
    private val watchNext = com.tivimax.player.tv.WatchNextPublisher(application)

    /** Oynatıcı açıldığı anda içeriğin film mi bölüm mü olduğu (ve bölümse dizi kimliği) burada tutulur. */
    private class WatchNextContext(val episode: SeriesEpisode?, val seriesId: Int?)
    private val watchNextContexts = java.util.concurrent.ConcurrentHashMap<Int, WatchNextContext>()
    private var watchDeepLinkJob: Job? = null

    init {
        if (watchNext.isSupported) {
            viewModelScope.launch {
                _currentScreen.collect { screen ->
                    val player = screen as? Screen.Player ?: return@collect
                    if (player.isLive) return@collect
                    val episode = currentPlayingEpisode.value?.first?.takeIf { it.id.toIntOrNull() == player.streamId }
                    // seriesInfoCache yalnız ana iş parçacığında okunur; bu toplayıcı ana iş parçacığında çalışır.
                    val seriesId = episode?.let { ep ->
                        // "Devam et" kartından açılan bölümde dizi bilgisi henüz gelmemiş olabilir
                        currentEpisodeSeriesId ?: seriesInfoCache.entries.firstOrNull { (_, info) ->
                            info.episodes?.values?.any { list -> list.any { it.id == ep.id } } == true
                        }?.key
                    }
                    if (watchNextContexts.size > 64) watchNextContexts.clear()
                    watchNextContexts[player.streamId] = WatchNextContext(episode, seriesId)
                }
            }
            // Oynatma listesi veya profil değişince eski listenin kayıtları silinir.
            viewModelScope.launch(Dispatchers.IO) {
                combine(playlistRepository.activePlaylistFlow, profileRepository.activeProfileFlow) { playlist, profile ->
                    "${playlist?.id ?: "-"}|${profile.id}"
                }
                    .distinctUntilChanged()
                    .catch { e -> Log.w("MainViewModel", "Watch Next scope flow failed (${e.javaClass.simpleName})") }
                    .collect { key -> watchNext.onScopeChanged(key) }
            }
        }
    }

    /** TV ana ekranı herkese açık olduğu için +18 içerik, kilit o an açık olsa bile yayınlanmaz. */
    private fun neverPublishedIds(categories: List<Pair<String, String>>): Set<String> =
        AdultFilter.blockedIds(categories, hiddenCategories.value, unlocked = false)

    /**
     * Uygulama dışından gelen açma isteklerinde (bağlantı, hatırlatıcı) engelli kategoriler.
     * Soğuk açılışta hazır engel kümesi henüz boş olabildiği için doğrudan hesaplanır.
     */
    private suspend fun blockedIdsNow(categories: List<Pair<String, String>>): Set<String> =
        AdultFilter.blockedIds(categories, preferences.lockedCategoriesFlow.first(), isParentalUnlocked.value)

    private suspend fun publishWatchNext(streamId: Int, positionMs: Long, durationMs: Long) {
        if (!watchNext.isSupported) return
        val ctx = watchNextContexts[streamId] ?: return
        try {
            val episode = ctx.episode
            if (episode != null) {
                val seriesId = ctx.seriesId ?: return
                val series = repository.getSeriesStreamsByIdsFlow(listOf(seriesId)).first().firstOrNull() ?: return
                val categories = seriesCategories.value.map { it.categoryId to it.categoryName }
                if (categories.isEmpty()) return
                if (series.categoryId in neverPublishedIds(categories)) {
                    watchNext.remove(com.tivimax.player.tv.WatchNextPublisher.episodeId(episode.id))
                    return
                }
                watchNext.publish(com.tivimax.player.tv.WatchNextPublisher.episodeEntry(series, episode, positionMs, durationMs))
            } else {
                val vod = repository.getVodStreamsByIdsFlow(listOf(streamId)).first().firstOrNull() ?: return
                val categories = vodCategories.value.map { it.categoryId to it.categoryName }
                if (categories.isEmpty()) return
                if (vod.categoryId in neverPublishedIds(categories)) {
                    watchNext.remove(com.tivimax.player.tv.WatchNextPublisher.vodId(streamId))
                    return
                }
                watchNext.publish(com.tivimax.player.tv.WatchNextPublisher.vodEntry(vod, positionMs, durationMs))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MainViewModel", "Watch Next publish failed (${e.javaClass.simpleName})")
        }
    }

    /**
     * Ana ekrandaki "Sıradaki" satırından gelen derin bağlantı: jawiptv://watch/vod/<id> veya
     * jawiptv://watch/episode/<seriesId>/<episodeId>. Veri hazır olunca içerik kaldığı yerden açılır;
     * bulunamazsa ya da kilitliyse sessizce ana ekranda kalınır.
     */
    fun openWatchDeepLink(uri: android.net.Uri?) {
        val link = com.tivimax.player.tv.WatchNextPublisher.parseDeepLink(uri) ?: return
        watchDeepLinkJob?.cancel()
        watchDeepLinkJob = viewModelScope.launch {
            kotlinx.coroutines.withTimeoutOrNull(120_000L) {
                isLoggedIn.first { it }
                currentScreen.first {
                    it is Screen.Home || it is Screen.Player || it is Screen.VodDetail ||
                        it is Screen.SeriesDetail || it is Screen.Search
                }
                showProfileSelect.first { !it }
                true
            } ?: return@launch
            try {
                when (link) {
                    is com.tivimax.player.tv.WatchNextPublisher.DeepLink.Vod -> {
                        val vod = withContext(Dispatchers.IO) {
                            repository.getVodStreamsByIdsFlow(listOf(link.streamId)).first().firstOrNull()
                        } ?: return@launch
                        val categories = kotlinx.coroutines.withTimeoutOrNull(2_000L) { vodCategories.first { it.isNotEmpty() } }
                            ?: return@launch
                        if (vod.categoryId in blockedIdsNow(categories.map { it.categoryId to it.categoryName })) return@launch
                        playVod(vod, resume = true)
                    }
                    is com.tivimax.player.tv.WatchNextPublisher.DeepLink.Episode -> {
                        val series = withContext(Dispatchers.IO) {
                            repository.getSeriesStreamsByIdsFlow(listOf(link.seriesId)).first().firstOrNull()
                        } ?: return@launch
                        val categories = kotlinx.coroutines.withTimeoutOrNull(2_000L) { seriesCategories.first { it.isNotEmpty() } }
                            ?: return@launch
                        if (series.categoryId in blockedIdsNow(categories.map { it.categoryId to it.categoryName })) return@launch
                        val info = seriesInfoCache[link.seriesId]
                            ?: repository.getSeriesInfo(link.seriesId).getOrNull()?.also { seriesInfoCache[link.seriesId] = it }
                            ?: return@launch
                        val episode = info.episodes?.values?.flatten()?.firstOrNull { it.id == link.episodeId }
                            ?: return@launch
                        loadSeriesDetail(series)
                        playSeriesEpisode(episode, series.name, resume = true, series = series)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MainViewModel", "Watch Next deep link failed (${e.javaClass.simpleName})")
            }
        }
    }

    fun setDeviceMode(mode: DeviceMode) {
        _deviceMode.value = mode
        viewModelScope.launch {
            preferences.setDeviceMode(mode)
        }
    }

    fun onDeviceModeSetupCompleted(selectedMode: DeviceMode) {
        _deviceMode.value = selectedMode
        selectedHomeTab.value = startHomeTab()
        viewModelScope.launch {
            preferences.setDeviceMode(selectedMode)
            checkUserLoginAndNavigate()
        }
    }

    /**
     * G-050: Liste "kuruldu" görünse de yedekten dönüşte içerik veritabanı boş gelir
     * (veritabanları yedeğe alınmaz). Canlı kanal, film ve dizi sayısı sıfırsa içerik yeniden indirilmeli.
     * Sayım IO iş parçacığında yapılır; okunamazsa eski davranış korunur (true).
     */
    private suspend fun hasLocalContent(): Boolean = withContext(Dispatchers.IO) {
        val db = repository.database ?: return@withContext true
        try {
            db.liveDao().getTotalStreamCount() > 0 ||
                db.vodDao().getTotalStreamCount() > 0 ||
                db.seriesDao().getTotalStreamCount() > 0
        } catch (e: Exception) {
            Log.w("MainViewModel", "hasLocalContent sayımı başarısız: ${e.message}")
            true
        }
    }

    fun checkUserLoginAndNavigate() {
        viewModelScope.launch {
            // G-025 Tek seferlik geçiş (Migration)
            playlistRepository.migrateIfNeeded(preferences)
            // G-024 HTTPS -> HTTP tek seferlik geçiş
            val firstRun = playlistRepository.migrateHttpsUrls(AppConfig.SERVER_URL_HTTPS, AppConfig.SERVER_URL_HTTP)
            val currentGlobalUrl = preferences.serverUrlFlow.first()
            if (firstRun && currentGlobalUrl.equals(AppConfig.SERVER_URL_HTTPS, ignoreCase = true)) {
                preferences.setServerUrl(AppConfig.SERVER_URL_HTTP)
            }

            val activePl = playlistRepository.getActivePlaylist()
            whatsNew.check(hadPlaylist = activePl != null)

            if (activePl != null) {
                // G-076: 2+ profil varsa ve "Açılışta profil sor" açıksa ana ekrandan önce "Kim izliyor?" gösterilir.
                if (profileRepository.getProfiles().size >= 2 && profileRepository.askProfileOnStartFlow.first()) {
                    _showProfileSelect.value = true
                }
                isDemoMode = false
                repository.updateCredentials(activePl.serverUrl, activePl.username, activePl.password, isM3u = activePl.isM3u)
                repository.switchDatabase(activePl.dbName)
                _isLoggedIn.value = true

                val expDate = preferences.expDateFlow.first()
                val maxCons = preferences.maxConnectionsFlow.first()
                val activeCons = preferences.activeConnectionsFlow.first()
                val status = preferences.statusFlow.first()
                val isTrial = preferences.isTrialFlow.first()
                val createdAt = preferences.createdAtFlow.first()

                userInfo.value = XtreamUserInfo(
                    username = activePl.username,
                    status = status,
                    expDate = expDate,
                    isTrial = isTrial,
                    createdAt = createdAt,
                    maxConnections = maxCons,
                    activeCons = activeCons,
                    auth = 1
                )

                if (activePl.isSynced && hasLocalContent()) {
                    navigateTo(Screen.Home, addToBackStack = false)
                    loadInitialData()
                    checkAndAutoStartLastChannel()
                    scheduleEpgSync() // G-060: son indirmeden 12 saat geçtiyse yenilenir
                } else {
                    navigateTo(Screen.PlaylistSync, addToBackStack = false)
                    startPlaylistSync(fromStep = 1)
                }

                refreshAccountInfo(silent = true)
            } else {
                navigateTo(Screen.Login, addToBackStack = false)
            }
        }
    }

    fun resetSessionState() {
        seriesFollowJob?.cancel()
        tvZapJob?.cancel()
        zapper.cancelPendingZap()
        detachMiniPlayer()
        playerManager.closeDualView()
        activePreviewChannel.value = null
        lastPlayedLiveChannel.value = null
        currentPlayingEpisode.value = null
        currentEpisodeSeriesId = null
        isDemoMode = false

        liveStreamJob?.cancel()
        vodStreamJob?.cancel()
        seriesStreamJob?.cancel()
        liveCategoriesJob?.cancel()
        vodCategoriesJob?.cancel()
        seriesCategoriesJob?.cancel()
        vodDetailJob?.cancel()
        seriesDetailJob?.cancel()
        detailPrefetchJob?.cancel()
        vodInfoCache.clear()
        focusedVodInfo.value = null
        seriesInfoCache.clear()
        channelEpgJob?.cancel()
        playJob?.cancel()
        universalSearch.cancelSearch()
        epgCache.clear()
        pastProgramsJobs.cancelChildren()
        pastProgramsMap.value = emptyMap()
        pastProgramsLoadedAt.clear()
        pastProgramsLoadedFrom.clear()
        catchupSession.value = null
        catalogPositions.clear()
        catalogFilters.clear()
        lastSelectedSeasonBySeries.clear()
        returnToEpisode = null

        newContent.dismiss()
        sessionEpoch.value += 1
        // Yeni listenin içeriği okunana dek ekranlar "içerik yok" yerine yükleniyor göstersin
        liveStreamsKey.value = null
        vodStreamsKey.value = null
        seriesStreamsKey.value = null
        liveLoadFailed.value = false
        vodLoadFailed.value = false
        seriesLoadFailed.value = false
        currentVodDetailFailed.value = false
        liveCategories.value = emptyList()
        liveStreams.value = emptyList()
        selectedLiveCategory.value = "all"
        liveSearchQuery.value = ""
        currentEpgList.value = emptyList()
        recentChannels.value = emptyList()

        vodCategories.value = emptyList()
        vodStreams.value = emptyList()
        selectedVodCategory.value = "all"
        vodSearchQuery.value = ""
        currentVodDetail.value = null
        _vodUseShelfMode.value = true

        seriesCategories.value = emptyList()
        seriesStreams.value = emptyList()
        selectedSeriesCategory.value = "all"
        seriesSearchQuery.value = ""
        currentSeriesInfo.value = null
        _seriesDetailLoading.value = false
        _seriesDetailError.value = null
        _seriesUseShelfMode.value = true

        universalSearchQuery.value = ""
        universalLiveResults.value = emptyList()
        universalVodResults.value = emptyList()
        universalSeriesResults.value = emptyList()
        universalProgramResults.value = emptyList()
        isUniversalSearching.value = false

        userInfo.value = null
        backStack.clear()
        selectedHomeTab.value = startHomeTab()
    }

    private val _isSwitchingPlaylist = MutableStateFlow(false)
    val isSwitchingPlaylist: StateFlow<Boolean> = _isSwitchingPlaylist.asStateFlow()

    val targetSettingsSection = MutableStateFlow<String?>(null)

    /** Alt menüde Ayarlar'a yeniden dokununca bölüm listesine döner. */
    fun openSettingsRoot() {
        targetSettingsSection.value = "ROOT"
    }

    fun openPlaylistsSettings() {
        targetSettingsSection.value = "PLAYLISTS"
        setSelectedHomeTab(HomeTab.SETTINGS)
    }

    fun switchPlaylist(targetId: String, onComplete: ((Boolean) -> Unit)? = null) {
        if (!_isSwitchingPlaylist.compareAndSet(false, true)) {
            onComplete?.invoke(false)
            return
        }
        viewModelScope.launch {
            var previousActive: Playlist? = null
            try {
                previousActive = playlistRepository.getActivePlaylist()
                val targetPlaylist = playlistRepository.getPlaylists().find { it.id == targetId }
                if (targetPlaylist == null) {
                    onComplete?.invoke(false)
                    return@launch
                }

                // 1. Oynatıcıyı kapat
                playerManager.release()

                // 2. Senkron/arama/EPG iptal et ve bellekteki tüm liste verisini sıfırla
                cancelPlaylistSync()
                resetSessionState()

                // Önceki listenin hatası ya da "Durdur" kararı yeni listenin güncellemesini bekletmesin
                if (previousActive?.id != targetPlaylist.id) {
                    autoSyncFailedAtMs = 0L
                    autoSyncFailures = 0
                    autoSyncStoppedByUser = false
                }

                // 3. Aktif listeyi değiştir
                playlistRepository.setActive(targetPlaylist.id)

                // 4. Kimlik bilgilerini ve veritabanını güncelle
                repository.updateCredentials(targetPlaylist.serverUrl, targetPlaylist.username, targetPlaylist.password, isM3u = targetPlaylist.isM3u)
                repository.switchDatabase(targetPlaylist.dbName)
                _isLoggedIn.value = true

                // 5. Yönlendir
                if (targetPlaylist.isSynced && hasLocalContent()) {
                    navigateTo(Screen.Home, addToBackStack = false)
                    loadInitialData()
                    scheduleEpgSync()
                } else {
                    navigateTo(Screen.PlaylistSync, addToBackStack = false)
                    startPlaylistSync(fromStep = 1)
                }

                // 6. Arka planda hesap bilgisini tazele
                account.resetRefreshThrottle()
                refreshAccountInfo(silent = true)

                onComplete?.invoke(true)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("MainViewModel", "switchPlaylist error (${e.javaClass.simpleName})")
                // Güvenlik ağı: Hata durumunda önceki listeye geri dön
                val prev = previousActive
                if (prev != null && prev.id != targetId) {
                    try {
                        playlistRepository.setActive(prev.id)
                        repository.updateCredentials(prev.serverUrl, prev.username, prev.password, isM3u = prev.isM3u)
                        // Önceki listenin içeriği hedef listenin kategorileriyle süzülmesin: içerik süzgeci kapanır,
                        // önceki listenin kategorileri okununca yeniden açılır
                        sessionEpoch.value += 1
                        liveStreamsKey.value = null
                        vodStreamsKey.value = null
                        seriesStreamsKey.value = null
                        liveCategories.value = emptyList()
                        vodCategories.value = emptyList()
                        seriesCategories.value = emptyList()
                        repository.switchDatabase(prev.dbName)
                        if (prev.isSynced) loadInitialData()
                    } catch (_: Exception) {}
                }
                withContext(Dispatchers.Main) {
                    UserMessages.show("Liste değiştirilemedi, önceki listeye dönüldü.")
                }
                onComplete?.invoke(false)
            } finally {
                _isSwitchingPlaylist.value = false
            }
        }
    }

    fun addPlaylist(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        onResult: ((Result<Playlist>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _loginLoading.value = true
            _loginError.value = null

            val cleanServer = if (serverUrl.isBlank() || serverUrl.contains("my-iptv-server")) {
                AppConfig.DEFAULT_SERVER_URL
            } else {
                com.tivimax.player.data.m3u.XtreamAccountUrl.serverUrlFrom(serverUrl)
            }

            val authResult = repository.authenticate(cleanServer, username, password)
            authResult.fold(
                onSuccess = { authResp ->
                    val existingPlaylists = playlistRepository.getPlaylists()
                    // Kurulumu yarıda kalmış aynı hesap varsa onun kaydı kullanılır
                    val unfinished = PlaylistRepository.findUnfinished(existingPlaylists, cleanServer, username)
                    val newId = unfinished?.id ?: if (existingPlaylists.isEmpty()) {
                        PlaylistRepository.DEFAULT_PLAYLIST_ID
                    } else {
                        java.util.UUID.randomUUID().toString()
                    }
                    val playlistName = name.trim().ifBlank {
                        if (username.isNotBlank()) username else "Oynatma Listesi"
                    }
                    val dbName = unfinished?.dbName ?: PlaylistRepository.dbNameFor(newId)

                    val newPlaylist = Playlist(
                        id = newId,
                        name = playlistName,
                        serverUrl = cleanServer,
                        username = username,
                        password = password,
                        dbName = dbName,
                        createdAt = System.currentTimeMillis(),
                        isSynced = false,
                        lastSyncAt = ""
                    )

                    playlistRepository.add(newPlaylist)

                    preferences.saveAuth(
                        username = username,
                        password = password,
                        serverUrl = cleanServer,
                        expDate = authResp.userInfo?.expDate ?: "",
                        maxCons = authResp.userInfo?.maxConnections ?: "",
                        activeCons = authResp.userInfo?.activeCons ?: "",
                        status = authResp.userInfo?.status ?: "",
                        isTrial = authResp.userInfo?.isTrial ?: "",
                        createdAt = authResp.userInfo?.createdAt ?: "",
                        playlistId = newId
                    )

                    _loginLoading.value = false
                    onResult?.invoke(Result.success(newPlaylist))

                    switchPlaylist(newId)
                },
                onFailure = { err ->
                    _loginLoading.value = false
                    val errorMsg = err.message ?: "Sunucuya bağlanılamadı. Bilgilerini kontrol et."
                    _loginError.value = errorMsg
                    onResult?.invoke(Result.failure(err))
                }
            )
        }
    }

    fun updatePlaylist(
        id: String,
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        onResult: ((Result<Playlist>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val playlists = playlistRepository.getPlaylists()
            val target = playlists.find { it.id == id }
            if (target == null) {
                onResult?.invoke(Result.failure(Exception("Liste bulunamadı.")))
                return@launch
            }

            val cleanServer = if (serverUrl.isBlank() || serverUrl.contains("my-iptv-server")) {
                AppConfig.DEFAULT_SERVER_URL
            } else {
                com.tivimax.player.data.m3u.XtreamAccountUrl.serverUrlFrom(serverUrl)
            }
            val newName = name.trim().ifBlank { target.name }
            val newUsername = username.trim()
            val newPassword = password.trim()

            val credentialsChanged = (target.serverUrl != cleanServer ||
                    target.username != newUsername ||
                    target.password != newPassword)

            if (!credentialsChanged) {
                // Sadece liste adı değişti
                val updated = target.copy(name = newName)
                playlistRepository.update(updated)
                onResult?.invoke(Result.success(updated))
                return@launch
            }

            // Kimlik bilgileri veya sunucu değişti -> Doğrula
            _loginLoading.value = true
            val authResult = repository.authenticate(cleanServer, newUsername, newPassword)
            authResult.fold(
                onSuccess = { authResp ->
                    _loginLoading.value = false
                    val updated = target.copy(
                        name = newName,
                        serverUrl = cleanServer,
                        username = newUsername,
                        password = newPassword,
                        isSynced = false,
                        lastSyncAt = ""
                    )
                    val differentProvider = PlaylistRepository.isDifferentProvider(
                        target.serverUrl, target.username, cleanServer, newUsername
                    )
                    if (differentProvider && id == playlistRepository.getActivePlaylistId()) {
                        // Süren eşitleme ve rehber indirmesi eski hesabın içeriğini yazıyor olabilir:
                        // kayıt değişmeden ve içerik silinmeden önce gerçekten bitmeleri beklenir
                        epgJob?.cancel()
                        syncJob?.cancelAndJoin()
                        epgJob?.cancelAndJoin()
                        cancelPlaylistSync()
                        autoSyncResume = null
                    }
                    playlistRepository.update(updated)

                    preferences.saveAuth(
                        username = newUsername,
                        password = newPassword,
                        serverUrl = cleanServer,
                        expDate = authResp.userInfo?.expDate ?: "",
                        maxCons = authResp.userInfo?.maxConnections ?: "",
                        activeCons = authResp.userInfo?.activeCons ?: "",
                        status = authResp.userInfo?.status ?: "",
                        isTrial = authResp.userInfo?.isTrial ?: "",
                        createdAt = authResp.userInfo?.createdAt ?: "",
                        playlistId = id
                    )
                    if (differentProvider) clearOldProviderContent(target)
                    if (target.serverUrl != cleanServer || target.username != newUsername) {
                        preferences.restartSeenCategories(id, isOtherProvider = differentProvider)
                    }

                    val activeId = playlistRepository.getActivePlaylistId()
                    if (id == activeId) {
                        if (differentProvider) {
                            // Eski hesabın kategorileri, seçimleri ve oynatma durumu bellekte kalmasın: oturum, liste
                            // değişimindeki gibi sıfırlanır. İçerik süzgeci de kapanır; yeni hesabın kategorileri
                            // okunmadan (eşitlemenin ilk adımı) hiçbir liste içerik yayınlamaz. Eşitleme bundan sonra başlar.
                            playerManager.release()
                            resetSessionState()
                        }
                        // "Hesabım" eski aboneliği göstermesin
                        authResp.userInfo?.let { userInfo.value = it }
                        account.resetRefreshThrottle()
                        vodInfoCache.clear()
                        focusedVodInfo.value = null
                        seriesInfoCache.clear()
                        repository.updateCredentials(cleanServer, newUsername, newPassword)
                        navigateTo(Screen.PlaylistSync, addToBackStack = false)
                        startPlaylistSync(fromStep = 1)
                    }

                    onResult?.invoke(Result.success(updated))
                },
                onFailure = { err ->
                    _loginLoading.value = false
                    val errorMsg = err.message ?: "Sunucuya bağlanılamadı. Bilgilerini kontrol et."
                    onResult?.invoke(Result.failure(Exception(errorMsg)))
                }
            )
        }
    }

    /**
     * Liste başka sağlayıcıya çevrildi: eski içerik yeni hesapla açılmaz ve eksik yanıt koruması
     * (safeStaleIds) yüzünden eşitlemede silinmeyebilir. Favoriler ve izleme geçmişi tercihlerde kalır.
     */
    private suspend fun clearOldProviderContent(old: Playlist) {
        try {
            if (old.id == playlistRepository.getActivePlaylistId()) {
                repository.clearContent(old.dbName)
                epgCache.clear()
            } else {
                withContext(Dispatchers.IO) { getApplication<Application>().deleteDatabase(old.dbName) }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("MainViewModel", "Eski içerik silinemedi (${e.javaClass.simpleName})")
        }
    }

    fun login(
        user: String,
        pass: String,
        serverUrl: String = AppConfig.DEFAULT_SERVER_URL,
        isAutoLogin: Boolean = false,
        playlistName: String? = null
    ) {
        val name = playlistName?.ifBlank { "Ana liste" } ?: if (user.isNotBlank()) user else "Ana liste"
        addPlaylist(
            name = name,
            serverUrl = serverUrl,
            username = user,
            password = pass
        ) { result ->
            result.onFailure {
                if (isAutoLogin) {
                    navigateTo(Screen.Login, addToBackStack = false)
                }
            }
        }
    }

    // ============================================================================
    // G-082: M3U LİSTE EKLEME / DÜZENLEME
    // ============================================================================

    private val m3uSync = com.tivimax.player.data.m3u.M3uSync(application, preferences)

    /** G-082: Liste adresi açılamadı ya da M3U değil. Adres hiçbir metinde gösterilmez. */
    private val m3uOpenError = "Liste açılamadı. Adresi kontrol et."

    /** G-082: Giriş ekranından M3U liste ile giriş. */
    fun loginM3u(playlistName: String, m3uUrl: String, epgUrl: String) {
        addM3uPlaylist(name = playlistName.ifBlank { "Ana liste" }, m3uUrl = m3uUrl, epgUrl = epgUrl)
    }

    /** G-082: Adres indirilebiliyor ve #EXTM3U ile başlıyorsa M3U listeyi ekler ve ona geçer; hesap adresiyse hesap olarak ekler. */
    fun addM3uPlaylist(
        name: String,
        m3uUrl: String,
        epgUrl: String,
        onResult: ((Result<Playlist>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _loginLoading.value = true
            _loginError.value = null
            val cleanUrl = UrlParts.withScheme(m3uUrl)
            val existingPlaylists = playlistRepository.getPlaylists()
            // Kurulumu yarıda kalmış aynı liste varsa onun kaydı kullanılır
            val unfinished = PlaylistRepository.findUnfinished(existingPlaylists, serverUrl = "", username = "", m3uUrl = cleanUrl)
            // Adres bir hesabın liste adresiyse hesap olarak eklenir: diziler ve geri izleme de gelir
            val account = com.tivimax.player.data.m3u.XtreamAccountUrl.parse(cleanUrl)
                ?.takeIf { unfinished == null && com.tivimax.player.data.m3u.XtreamAccountUrl.isOwnGuide(epgUrl, it) }
            var openError = m3uOpenError
            if (account != null) {
                val auth = repository.authenticate(account.serverUrl, account.username, account.password)
                if (auth.isSuccess) {
                    addPlaylist(
                        name = name.trim().ifBlank { "Oynatma Listesi" },
                        serverUrl = account.serverUrl,
                        username = account.username,
                        password = account.password,
                        onResult = onResult
                    )
                    return@launch
                }
                // Liste de açılmazsa asıl neden (abonelik) gösterilir
                val inactive = auth.exceptionOrNull() as? com.tivimax.player.data.repository.SubscriptionInactiveException
                openError = inactive?.message ?: m3uOpenError
            }
            val ok = cleanUrl.isNotEmpty() && m3uSync.probe(cleanUrl)
            if (!ok) {
                _loginLoading.value = false
                _loginError.value = openError
                onResult?.invoke(Result.failure(Exception(openError)))
                return@launch
            }
            val newId = unfinished?.id ?: if (existingPlaylists.isEmpty()) {
                PlaylistRepository.DEFAULT_PLAYLIST_ID
            } else {
                java.util.UUID.randomUUID().toString()
            }
            val newPlaylist = Playlist(
                id = newId,
                name = name.trim().ifBlank { "Oynatma Listesi" },
                serverUrl = "",
                username = "",
                password = "",
                dbName = unfinished?.dbName ?: PlaylistRepository.dbNameFor(newId),
                createdAt = System.currentTimeMillis(),
                isSynced = false,
                lastSyncAt = "",
                type = Playlist.TYPE_M3U,
                m3uUrl = cleanUrl,
                epgUrl = UrlParts.withScheme(epgUrl)
            )
            playlistRepository.add(newPlaylist)
            _loginLoading.value = false
            onResult?.invoke(Result.success(newPlaylist))
            switchPlaylist(newId)
        }
    }

    /** G-082: M3U listeyi düzenler. Adres değiştiyse doğrulanır ve (etkin listeyse) yeniden eşitlenir. */
    fun updateM3uPlaylist(
        id: String,
        name: String,
        m3uUrl: String,
        epgUrl: String,
        onResult: ((Result<Playlist>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val target = playlistRepository.getPlaylists().find { it.id == id }
            if (target == null) {
                onResult?.invoke(Result.failure(Exception("Liste bulunamadı.")))
                return@launch
            }
            val newName = name.trim().ifBlank { target.name }
            val newUrl = UrlParts.withScheme(m3uUrl)
            val newEpg = UrlParts.withScheme(epgUrl)
            val urlChanged = newUrl != target.m3uUrl
            if (urlChanged) {
                _loginLoading.value = true
                val ok = newUrl.isNotEmpty() && m3uSync.probe(newUrl)
                _loginLoading.value = false
                if (!ok) {
                    onResult?.invoke(Result.failure(Exception(m3uOpenError)))
                    return@launch
                }
            }
            val updated = target.copy(
                name = newName,
                m3uUrl = newUrl,
                epgUrl = newEpg,
                isSynced = if (urlChanged) false else target.isSynced,
                lastSyncAt = if (urlChanged) "" else target.lastSyncAt
            )
            playlistRepository.update(updated)
            if (urlChanged) preferences.restartSeenCategories(id, isOtherProvider = false)
            val isActive = id == playlistRepository.getActivePlaylistId()
            if (isActive && urlChanged) {
                vodInfoCache.clear()
                focusedVodInfo.value = null
                seriesInfoCache.clear()
                navigateTo(Screen.PlaylistSync, addToBackStack = false)
                startPlaylistSync(fromStep = 1)
            } else if (isActive && newEpg != target.epgUrl && newEpg.isNotEmpty()) {
                // Rehber adresi değişti: rehber hemen yeni adresten iner
                viewModelScope.launch(Dispatchers.IO) {
                    if (epgRepository.syncIfNeeded(force = true, xmltvUrl = newEpg)) epgCache.refreshFromDatabase()
                }
            }
            onResult?.invoke(Result.success(updated))
        }
    }

    fun removePlaylist(id: String, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            val playlists = playlistRepository.getPlaylists()
            val toRemove = playlists.find { it.id == id } ?: return@launch
            val activeId = playlistRepository.getActivePlaylistId()
            val isRemovingActive = (id == activeId)

            if (isRemovingActive) {
                playerManager.release()
                cancelPlaylistSync()
                resetSessionState()
                repository.closeActiveDatabase()
            }

            // 1. Veritabanı dosyasını sil (aktif veritabanı kapatıldıktan sonra)
            withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().deleteDatabase(toRemove.dbName)
                } catch (e: Exception) {
                    Log.w("MainViewModel", "deleteDatabase failed (${e.javaClass.simpleName})")
                }
            }

            // 2. Tercihleri sil (silinen listenin hatırlatıcı alarmları da kaldırılır)
            val removedReminders = preferences.storedProgramReminders(playlistId = id)
            preferences.removePlaylistPreferences(id)
            com.tivimax.player.data.reminder.ReminderScheduler.cancelRemoved(
                getApplication(), removedReminders, preferences.storedProgramReminders()
            )

            // 3. PlaylistRepository'den kaldır
            val nextActive = playlistRepository.remove(id)

            // 4. Yönlendirme
            if (isRemovingActive) {
                if (nextActive != null) {
                    switchPlaylist(nextActive.id)
                } else {
                    preferences.logout(id)
                    _isLoggedIn.value = false
                    navigateTo(Screen.Login, addToBackStack = false)
                }
            }
            onComplete?.invoke()
        }
    }

    fun logout() {
        viewModelScope.launch {
            val activeId = playlistRepository.getActivePlaylistId()
            val playlists = playlistRepository.getPlaylists()
            if (playlists.any { it.id == activeId }) {
                removePlaylist(activeId)
            } else {
                playerManager.release()
                cancelPlaylistSync()
                resetSessionState()
                repository.closeActiveDatabase()
                preferences.logout(activeId)
                _isLoggedIn.value = false
                navigateTo(Screen.Login, addToBackStack = false)
            }
        }
    }

    // ============================================================================
    // OYNATMA LİSTESİ CANLI SENKRONİZASYON (5 ADIMLI ÇEKİRDEK İŞLEM)
    // ============================================================================

    private var syncJob: Job? = null

    /** G-029: Şu anki senkron arka planda mı çalışıyor? */
    private var isBackgroundSyncRun = false

    /** Şu anki arka plan senkronunu "Listeyi otomatik güncelle" ayarı mı başlattı? (şerit göstermez, yayını kesmez) */
    private var isAutoSyncRun = false
    private var autoSyncPlaylistId: String? = null

    /** Oynatma yüzünden yarım kalan otomatik güncellemenin listesi ve kaldığı adım. */
    private var autoSyncResume: Pair<String, Int>? = null
    private var autoSyncFailedAtMs = 0L
    private var autoSyncFailures = 0

    /** Kullanıcı "Durdur" dedi: en uzun bekleme uygulanır, uygulamaya yeniden girmek de kısaltmaz. */
    private var autoSyncStoppedByUser = false

    /** Süresi iyice geçmiş otomatik güncelleme sürüyor: film ya da dizi açılsa da durdurulmaz. */
    private var isAutoSyncOverdue = false

    /** Uygulamaya her girişte (açılış ya da arka plandan dönüş) artar. */
    private val appEntries = MutableStateFlow(0)

    /** Uygulama ekrana geldi: zamanı geçen liste, sıradaki periyodik denetim beklenmeden güncellenir. */
    fun onAppEntered() {
        val waited = SystemClock.elapsedRealtime() - autoSyncFailedAtMs
        if (!autoSyncStoppedByUser && waited >= PlaylistAutoUpdate.RETRY_ON_ENTRY_MS) autoSyncFailedAtMs = 0L
        appEntries.update { it + 1 }
    }

    val playlistAutoUpdateHours = preferences.playlistAutoUpdateHoursFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaylistAutoUpdate.DEFAULT_HOURS)

    init {
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(PlaylistAutoUpdate.CHECK_INTERVAL_MS)
                autoUpdatePlaylistIfDue()
                refreshEpgIfStale()
            }
        }
        // Periyodik denetim cihaz uyurken ilerlemez; uygulamaya girince, liste değişince ve oynatıcıdan çıkınca ayrıca bakılır
        viewModelScope.launch {
            combine(appEntries, _currentScreen, activePlaylist.map { it?.id }, _isLoggedIn) { entry, screen, id, loggedIn ->
                listOf(entry, screen, id, loggedIn)
            }.distinctUntilChanged().collectLatest {
                kotlinx.coroutines.delay(PlaylistAutoUpdate.ENTRY_CHECK_DELAY_MS)
                autoUpdatePlaylistIfDue()
                refreshEpgIfStale()
            }
        }
    }

    fun setPlaylistAutoUpdateHours(hours: Int) {
        viewModelScope.launch {
            preferences.setPlaylistAutoUpdateHours(hours)
            autoSyncFailedAtMs = 0L
            autoSyncStoppedByUser = false
            autoUpdatePlaylistIfDue()
        }
    }

    /** Uygulama önde ve başka güncelleme yokken zamanı gelen listeyi sessizce yeniler; izlerken yalnız iyice gecikmişse. */
    private suspend fun autoUpdatePlaylistIfDue() {
        val hours = preferences.playlistAutoUpdateHoursFlow.first()
        val active = playlistRepository.getActivePlaylist() ?: return
        if (!active.isSynced || isDemoMode || !_isLoggedIn.value) return
        val lastMs = preferences.getPlaylistFullSyncMs(active.id).takeIf { it > 0L }
            ?: PlaylistAutoUpdate.parseSyncTime(active.lastSyncAt)
        val now = System.currentTimeMillis()
        if (!PlaylistAutoUpdate.isDue(lastMs, hours, now)) return
        if (autoSyncFailedAtMs > 0L &&
            SystemClock.elapsedRealtime() - autoSyncFailedAtMs <
            PlaylistAutoUpdate.retryWaitMs(if (autoSyncStoppedByUser) Int.MAX_VALUE else autoSyncFailures)
        ) return
        val overdue = PlaylistAutoUpdate.isOverdue(lastMs, hours, now)
        val screen = _currentScreen.value
        val screenAllows = screen is Screen.Home || screen is Screen.Search ||
            screen is Screen.VodDetail || screen is Screen.SeriesDetail || (screen is Screen.Player && overdue)
        if (!screenAllows || playerManager.isDualViewActive.value) return
        if (!com.tivimax.player.data.reminder.ReminderEvents.isForeground) return
        if (syncJob?.isActive == true || _isSwitchingPlaylist.value) return
        // TV'de tam ekran yayın ana ekranın içinde oynar; izlerken takılmasın diye ertelenir, ama sonsuza dek değil
        if (isWatchingFullscreen() && !overdue) return
        val fromStep = autoSyncResume?.takeIf { it.first == active.id }?.second ?: 1
        isAutoSyncOverdue = overdue
        startPlaylistSync(fromStep = fromStep, background = true, automatic = true)
    }

    /** Tamamlanan güncellemeyi (elle ya da otomatik) otomatik güncellemenin başlangıcı olarak kaydeder. */
    private suspend fun markFullSyncDone(playlistId: String) {
        preferences.setPlaylistFullSyncMs(System.currentTimeMillis(), playlistId)
        autoSyncResume = null
        autoSyncFailedAtMs = 0L
        autoSyncFailures = 0
        autoSyncStoppedByUser = false
    }

    /** G-029: Ana ekran şeridi için durum. */
    val backgroundSyncStatus = MutableStateFlow(BackgroundSyncStatus.HIDDEN)

    fun openPlaylistSync() {
        startPlaylistSync(fromStep = 1)
        navigateTo(Screen.PlaylistSync, addToBackStack = true)
    }

    /**
     * G-029: "İçerikleri güncelle" düğmesi bunu çağırır.
     * Liste daha önce kurulduysa arka planda günceller; kurulmadıysa bugünkü tam ekran akışı açar.
     */
    fun refreshPlaylistContent() {
        viewModelScope.launch {
            val active = playlistRepository.getActivePlaylist()
            if (active != null && active.isSynced) {
                startPlaylistSync(fromStep = 1, background = true)
            } else {
                openPlaylistSync()
            }
        }
    }

    /** Yarıda kalan ya da hata veren güncellemeyi baştan başlatmadan, kaldığı adımdan arka planda sürdürür. */
    fun resumePlaylistUpdate() {
        val state = playlistSyncState.value
        startPlaylistSync(fromStep = state.failedStepIndex ?: state.currentStepIndex.coerceAtLeast(1), background = true)
    }

    /** Yarıda kalan güncelleme var; şerit kapansa da Ayarlar kaldığı yerden sürdürmeyi önerir. */
    val canResumePlaylistUpdate = MutableStateFlow(false)

    /** Kullanıcı "Durdur" dediğinde: otomatik güncelleme de birkaç dakika sonra kendiliğinden yeniden başlamaz. */
    fun stopPlaylistUpdateByUser() {
        val wasRunning = playlistSyncState.value.isSyncing
        cancelPlaylistSync()
        canResumePlaylistUpdate.value = wasRunning
        autoSyncFailedAtMs = SystemClock.elapsedRealtime()
        autoSyncStoppedByUser = true
    }

    /** Durdu ya da hata verdi bilgisi ekranda takılı kalmasın. */
    private fun hideBannerLater(status: BackgroundSyncStatus) {
        backgroundSyncStatus.value = status
        canResumePlaylistUpdate.value = true
        viewModelScope.launch {
            delay(BANNER_VISIBLE_MS)
            if (backgroundSyncStatus.value == status) backgroundSyncStatus.value = BackgroundSyncStatus.HIDDEN
        }
    }

    /**
     * G-029: Oynatma başlarken çağrılır. Arka plan güncellemesi sürüyorsa durdurur.
     * Otomatik güncelleme canlı kanal ([live]) açılınca sürer: önizleme ve kanal gezme her seferinde durdurursa liste hiç
     * yenilenmez. Film ve dizide durur, ama iyice gecikmişse orada da sürer.
     */
    private fun stopBackgroundSyncForPlayback(live: Boolean = false) {
        if (isBackgroundSyncRun && syncJob?.isActive == true) {
            if (isAutoSyncRun && (live || isAutoSyncOverdue)) return
            syncJob?.cancel()
            syncJob = null
            isBackgroundSyncRun = false
            val interrupted = playlistSyncState.value
            playlistSyncState.update { it.copy(isSyncing = false) }
            if (isAutoSyncRun) {
                // Otomatik güncelleme sessizce bırakılır, sonraki denetimde kaldığı adımdan sürer
                isAutoSyncRun = false
                autoSyncResume = autoSyncPlaylistId?.takeIf { interrupted.isSyncing }?.let { it to interrupted.currentStepIndex }
            } else {
                hideBannerLater(BackgroundSyncStatus.STOPPED)
            }
        }
    }

    fun retryFailedSyncStep() {
        val failed = playlistSyncState.value.failedStepIndex ?: 1
        startPlaylistSync(fromStep = failed)
    }

    fun cancelPlaylistSync() {
        syncJob?.cancel()
        syncJob = null
        playlistSyncState.update { it.copy(isSyncing = false) }
        isBackgroundSyncRun = false
        isAutoSyncRun = false
        canResumePlaylistUpdate.value = false
        backgroundSyncStatus.value = BackgroundSyncStatus.HIDDEN
    }

    private fun mapSyncErrorToUserMessage(error: Throwable?): String {
        val rawMsg = error?.message ?: error?.localizedMessage ?: ""
        val is429or503 = rawMsg.contains("429") || rawMsg.contains("503") || rawMsg.contains("502")
        val isAuthError = rawMsg.contains("401") || rawMsg.contains("403")
        val isNetworkOrTimeout = error is java.net.SocketTimeoutException ||
                error is java.io.IOException ||
                rawMsg.contains("timeout", ignoreCase = true) ||
                rawMsg.contains("connect", ignoreCase = true)
        val subscription = com.tivimax.player.data.repository.knownSubscriptionProblem(
            userInfo.value?.status, userInfo.value?.expDate, System.currentTimeMillis() / 1000L
        )

        return when {
            is429or503 -> "Sunucu şu an yoğun. Birkaç dakika sonra tekrar dene."
            subscription != null && (isAuthError || !isNetworkOrTimeout) -> subscription
            isAuthError -> "Hesap bilgileri reddedildi. Aboneliğini kontrol et."
            isNetworkOrTimeout -> "Bağlantı kurulamadı. İnternetini kontrol et."
            else -> "İçerik alınamadı. Tekrar dene."
        }
    }

    fun startPlaylistSync(fromStep: Int = 1, background: Boolean = false, automatic: Boolean = false) {
        syncJob?.cancel()

        canResumePlaylistUpdate.value = false
        isBackgroundSyncRun = background
        isAutoSyncRun = automatic
        autoSyncPlaylistId = null
        backgroundSyncStatus.value = if (background && !automatic) BackgroundSyncStatus.RUNNING else BackgroundSyncStatus.HIDDEN

        // Senkron başlarken bağlantı tutan oynatıcıları ve prewarmer'ı durdur.
        // Otomatik güncelleme kullanıcının açtığı yayını (TV'de rehber önizlemesi, mini oynatıcı) kesmez.
        if (!automatic) {
            closeMiniPlayer()
            playerManager.release()
            vodPrewarmer.cancelAll("Playlist sync")
        }

        // İlk kurulumda kanallar hazır, rehber daha başlamadı
        val epgPending = java.util.concurrent.atomic.AtomicBoolean(false)
        val job = viewModelScope.launch(Dispatchers.IO) {
            val targetPlaylistId = playlistRepository.getActivePlaylistId()
            if (automatic) autoSyncPlaylistId = targetPlaylistId
            // G-082: M3U listenin kendi 4 adımlı akışı var; Xtream akışı aşağıda aynen çalışır
            val activeForSync = playlistRepository.getActivePlaylist()
            if (activeForSync != null && activeForSync.id == targetPlaylistId && activeForSync.isM3u) {
                runM3uPlaylistSync(activeForSync, fromStep, background)
                return@launch
            }
            // G-082: Önceki eşitleme M3U adımlarıyla kaldıysa Xtream'in 5 adımına dönülür
            val baseSteps = playlistSyncState.value.steps.takeIf { it.size == PlaylistSyncState().steps.size }
                ?: PlaylistSyncState().steps
            val initialSteps = baseSteps.mapIndexed { index, step ->
                val num = index + 1
                when {
                    num < fromStep -> step.copy(status = SyncStepStatus.COMPLETED)
                    num == fromStep -> step.copy(status = SyncStepStatus.IN_PROGRESS, progress = -1f, errorMessage = null)
                    else -> step.copy(status = SyncStepStatus.PENDING, detailText = "", progress = 0f, errorMessage = null)
                }
            }

            playlistSyncState.value = PlaylistSyncState(
                isSyncing = true,
                currentStepIndex = fromStep,
                steps = initialSteps,
                isCompleted = false,
                failedStepIndex = null,
                errorMessage = null
            )

            val onRetryCallback: (Int, Int, Int) -> Unit = { attempt, max, _ ->
                val curStep = playlistSyncState.value.currentStepIndex
                updateStep(curStep, SyncStepStatus.IN_PROGRESS, "Sunucu yoğun, tekrar deneniyor… ($attempt/$max)", -1f)
            }

            // 1. Adım: Kategoriler
            if (fromStep <= 1) {
                updateStep(1, SyncStepStatus.IN_PROGRESS, "Kategoriler alınıyor (Canlı TV, Film ve Dizi)...", -1f)
                val catRes = repository.syncAllCategories(onRetry = onRetryCallback)
                if (catRes.isFailure) {
                    val ex = catRes.exceptionOrNull()
                    Log.w("MainViewModel", "Kategori senkronizasyon hatası (${ex?.javaClass?.simpleName})")
                    failStep(1, mapSyncErrorToUserMessage(ex))
                    return@launch
                }
                val catData = catRes.getOrNull()
                val total = catData?.totalCount ?: 0
                updateStep(1, SyncStepStatus.COMPLETED, "$total Kategori hazır", 1f)
                // "Arayüze geç" ile erken girilince kategoriler ve +18 süzgeci hazır olsun
                if (!background) withContext(Dispatchers.Main) { loadAllCategories() }
            } else if (fromStep <= 4) {
                // Kaldığı adımdan sürüyor: arada eklenen +18 kategori bilinmezse içeriği süzülmeden görünür
                val categories = repository.syncAllCategories(onRetry = onRetryCallback)
                categories.exceptionOrNull()?.let {
                    Log.w("MainViewModel", "Kategoriler yenilenemedi (${it.javaClass.simpleName})")
                    failStep(fromStep, mapSyncErrorToUserMessage(it))
                    return@launch
                }
            }

            // 2. Adım: Canlı TV Kanalları
            if (fromStep <= 2) {
                updateStep(2, SyncStepStatus.IN_PROGRESS, "Canlı TV kanalları kaydediliyor...", -1f)
                val liveRes = repository.syncLiveStreams(
                    onProgress = { count ->
                        updateStep(2, SyncStepStatus.IN_PROGRESS, "$count kanal kaydedildi", -1f)
                    },
                    onRetry = onRetryCallback
                )
                if (liveRes.isFailure) {
                    val ex = liveRes.exceptionOrNull()
                    Log.w("MainViewModel", "Canlı TV senkronizasyon hatası (${ex?.javaClass?.simpleName})")
                    failStep(2, mapSyncErrorToUserMessage(ex))
                    return@launch
                }
                val liveCount = liveRes.getOrNull() ?: 0
                updateStep(2, SyncStepStatus.COMPLETED, "$liveCount canlı kanal hazır", 1f)

                // Aktif liste değişmediyse ilk kurulumu geçerli say ve Canlı TV'yi yükle
                val activeId = playlistRepository.getActivePlaylistId()
                if (activeId != targetPlaylistId) return@launch
                // Liste kullanılabilir; "son güncelleme" zamanı ancak bütün adımlar bitince yazılır
                preferences.setPlaylistSynced(true, playlistId = targetPlaylistId)
                playlistRepository.markSynced(targetPlaylistId, timestamp = null)
                // G-060: Rehber, film ve dizi yazımını bekletmesin diye sona kalır; adımlar yarıda kalırsa aşağıda başlar
                if (!background) epgPending.set(true)
                if (!background) {
                    withContext(Dispatchers.Main) {
                        loadAllCategories()
                        loadLiveStreams("all")
                    }
                }
            }

            // PHP-FPM / Nginx worker'larının rahatlaması için dinlenme payı
            kotlinx.coroutines.delay(1000)

            // 3. Adım: VOD (Film)
            if (fromStep <= 3) {
                updateStep(3, SyncStepStatus.IN_PROGRESS, "Filmler hazırlanıyor...", -1f)
                newContent.beginMovies(targetPlaylistId)
                val vodRes = repository.syncVodStreams(
                    onProgress = { count, status ->
                        updateStep(3, SyncStepStatus.IN_PROGRESS, status, -1f)
                    },
                    onRetry = onRetryCallback
                )
                if (vodRes.isFailure) {
                    val ex = vodRes.exceptionOrNull()
                    Log.w("MainViewModel", "Film senkronizasyon hatası (${ex?.javaClass?.simpleName})")
                    failStep(3, mapSyncErrorToUserMessage(ex))
                    return@launch
                }
                val vodCount = vodRes.getOrNull() ?: 0
                newContent.finishMovies(targetPlaylistId)
                updateStep(3, SyncStepStatus.COMPLETED, "$vodCount film hazır", 1f)
            }

            // PHP-FPM / Nginx worker'larının rahatlaması için dinlenme payı
            kotlinx.coroutines.delay(1000)

            // 4. Adım: Diziler
            if (fromStep <= 4) {
                updateStep(4, SyncStepStatus.IN_PROGRESS, "Diziler hazırlanıyor...", -1f)
                newContent.beginSeries(targetPlaylistId)
                val seriesRes = repository.syncSeriesStreams(
                    onProgress = { count, status ->
                        updateStep(4, SyncStepStatus.IN_PROGRESS, status, -1f)
                    },
                    onRetry = onRetryCallback
                )
                if (seriesRes.isFailure) {
                    val ex = seriesRes.exceptionOrNull()
                    Log.w("MainViewModel", "Dizi senkronizasyon hatası (${ex?.javaClass?.simpleName})")
                    failStep(4, mapSyncErrorToUserMessage(ex))
                    return@launch
                }
                val seriesCount = seriesRes.getOrNull() ?: 0
                newContent.finishSeries(targetPlaylistId)
                updateStep(4, SyncStepStatus.COMPLETED, "$seriesCount dizi hazır", 1f)
            }

            // 5. Adım: Optimizasyon ve Önbellek
            if (fromStep <= 5) {
                updateStep(5, SyncStepStatus.IN_PROGRESS, "Son hazırlıklar yapılıyor...", -1f)
                val optRes = repository.optimizeAndPreload()
                if (optRes.isFailure) {
                    val ex = optRes.exceptionOrNull()
                    Log.w("MainViewModel", "Optimizasyon hatası (${ex?.javaClass?.simpleName})")
                    failStep(5, mapSyncErrorToUserMessage(ex))
                    return@launch
                }
                updateStep(5, SyncStepStatus.COMPLETED, "Tüm içerikler anında açılmaya hazır!", 1f)
            }

            // Aktif liste senkron sırasında değiştiyse işaretleme/yönlendirme yapma
            val currentActiveId = playlistRepository.getActivePlaylistId()
            if (currentActiveId != targetPlaylistId) return@launch

            // Bellek önbelleklerini temizle ve yenile
            repository.clearCache()

            // Arama sonuçlarını temizle; sorgu varsa yeniden çalıştır
            universalLiveResults.value = emptyList()
            universalVodResults.value = emptyList()
            universalSeriesResults.value = emptyList()
            universalProgramResults.value = emptyList()
            val activeUniversalQuery = universalSearchQuery.value
            if (activeUniversalQuery.isNotBlank()) {
                setUniversalSearchQuery(activeUniversalQuery)
            }

            // Başarıyla tamamlandı
            val nowStr = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            preferences.setPlaylistSynced(true, nowStr, playlistId = targetPlaylistId)
            playlistRepository.markSynced(targetPlaylistId, nowStr)
            markFullSyncDone(targetPlaylistId)
            epgPending.set(false)
            scheduleEpgSync(userRequested = !automatic)
            // Ayrı iştir: bölümlere bakılırken güncelleme "sürüyor" görünmesin
            seriesFollowJob?.cancel()
            seriesFollowJob = viewModelScope.launch { seriesFollow.checkAfterSync(targetPlaylistId) }
            if (background) {
                loadAccountContentCounts()
            } else {
                withContext(Dispatchers.Main) { loadContentAfterSetup() }
            }

            playlistSyncState.value = playlistSyncState.value.copy(
                isSyncing = false,
                isCompleted = true,
                currentStepIndex = 5
            )

            if (background) {
                isBackgroundSyncRun = false
                if (isAutoSyncRun) {
                    isAutoSyncRun = false
                    return@launch
                }
                backgroundSyncStatus.value = BackgroundSyncStatus.DONE
                kotlinx.coroutines.delay(3000)
                if (backgroundSyncStatus.value == BackgroundSyncStatus.DONE) {
                    backgroundSyncStatus.value = BackgroundSyncStatus.HIDDEN
                }
                return@launch
            }

            // 1.5 saniye sonra kullanıcıyı otomatik olarak Ana Ekrana yönlendir (Main thread üzerinde)
            kotlinx.coroutines.delay(1500)
            withContext(Dispatchers.Main) {
                if (_currentScreen.value == Screen.PlaylistSync) {
                    navigateTo(Screen.Home, addToBackStack = false)
                }
            }
        }
        syncJob = job
        // Film/dizi adımı hata verdi ya da kullanıcı kurulumdan erken çıktı: rehber yine de insin.
        // Yerine yeni bir güncelleme başladıysa ya da liste değişiyorsa rehberi onlar başlatır.
        job.invokeOnCompletion {
            val replaced = syncJob !== job && syncJob?.isActive == true
            if (epgPending.get() && !replaced && !_isSwitchingPlaylist.value) scheduleEpgSync(userRequested = true)
        }
    }

    /**
     * G-082: M3U liste eşitlemesi: Liste indiriliyor → Kanallar → Filmler → Program rehberi.
     * Liste dosyası diske iner, satır satır okunur. Kanallar ve filmler ayrı geçişlerde yazılır; hata olursa eski içerik kalır.
     * Program rehberi adımı hata verse de eşitlemeyi düşürmez. Liste adresi hiçbir log'a/metne yazılmaz.
     */
    private suspend fun runM3uPlaylistSync(playlist: Playlist, fromStep: Int, background: Boolean) {
        val targetPlaylistId = playlist.id
        // Kanal/film adımları dosyaya bağlı: yeniden denemede liste baştan indirilir; yalnız rehber adımı tek başına tekrarlanır
        val startStep = if (fromStep >= 4) 4 else 1
        val initialSteps = M3U_SYNC_STEPS.map { step ->
            when {
                step.stepNumber < startStep -> step.copy(status = SyncStepStatus.COMPLETED)
                step.stepNumber == startStep -> step.copy(status = SyncStepStatus.IN_PROGRESS, progress = -1f)
                else -> step
            }
        }
        playlistSyncState.value = PlaylistSyncState(
            isSyncing = true,
            currentStepIndex = startStep,
            steps = initialSteps,
            isCompleted = false,
            failedStepIndex = null,
            errorMessage = null
        )

        var headerEpgUrl: String? = null
        if (startStep <= 3) {
            val db = repository.database
            if (db == null) {
                failStep(1, "İçerik alınamadı. Tekrar dene.")
                return
            }
            // 1. Adım: Liste indiriliyor
            updateStep(1, SyncStepStatus.IN_PROGRESS, "Liste indiriliyor...", -1f)
            val file = try {
                m3uSync.download(playlist.m3uUrl) { bytes ->
                    updateStep(1, SyncStepStatus.IN_PROGRESS, "${com.tivimax.player.data.repository.formatMegabytes(bytes)} indirildi", -1f)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("MainViewModel", "M3U liste indirilemedi (${e.javaClass.simpleName})")
                failStep(1, m3uOpenError)
                return
            }
            try {
                updateStep(1, SyncStepStatus.COMPLETED, "Liste indirildi", 1f)

                // 2. Adım: Kanallar
                updateStep(2, SyncStepStatus.IN_PROGRESS, "Kanallar kaydediliyor...", -1f)
                val liveResult = try {
                    // Yeni +18 kategoriler içerikten önce süzgece girer; içerikleri bir an bile görünmez
                    val prepared = m3uSync.prepareCategories(db, file, targetPlaylistId) { AdultFilter.isAdult(it) }
                    categoryAccess.awaitFilter(liveContentFilter, prepared.adultLive, prepared.hiddenLive)
                    categoryAccess.awaitFilter(vodContentFilter, prepared.adultMovies, prepared.hiddenMovies)
                    m3uSync.importLive(db, file, targetPlaylistId) { count ->
                        updateStep(2, SyncStepStatus.IN_PROGRESS, "$count kanal kaydedildi", -1f)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.w("MainViewModel", "M3U kanalları yazılamadı (${e.javaClass.simpleName})")
                    failStep(2, "Liste okunamadı. Adresi kontrol et.")
                    return
                }
                headerEpgUrl = liveResult.epgUrl
                repository.clearMemoryCaches()
                updateStep(2, SyncStepStatus.COMPLETED, "${liveResult.savedCount} canlı kanal hazır", 1f)

                if (playlistRepository.getActivePlaylistId() != targetPlaylistId) return
                // Liste kullanılabilir; "son güncelleme" zamanı ancak bütün adımlar bitince yazılır
                preferences.setPlaylistSynced(true, playlistId = targetPlaylistId)
                playlistRepository.markSynced(targetPlaylistId, timestamp = null)
                if (!background) {
                    withContext(Dispatchers.Main) {
                        loadAllCategories()
                        loadLiveStreams("all")
                    }
                }

                // 3. Adım: Filmler
                updateStep(3, SyncStepStatus.IN_PROGRESS, "Filmler kaydediliyor...", -1f)
                newContent.beginMovies(targetPlaylistId)
                val vodCount = try {
                    m3uSync.importMovies(db, file, targetPlaylistId) { count ->
                        updateStep(3, SyncStepStatus.IN_PROGRESS, "$count film kaydedildi", -1f)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.w("MainViewModel", "M3U filmleri yazılamadı (${e.javaClass.simpleName})")
                    failStep(3, "İçerik alınamadı. Tekrar dene.")
                    return
                }
                newContent.finishMovies(targetPlaylistId)
                updateStep(3, SyncStepStatus.COMPLETED, if (vodCount > 0) "$vodCount film hazır" else "Bu listede film yok", 1f)
            } finally {
                try { file.delete() } catch (_: Exception) { /* sessiz: geçici dosya silinemedi */ }
            }
        }

        // 4. Adım: Program rehberi (harici adres; kullanıcı girmediyse listedeki adres)
        updateStep(4, SyncStepStatus.IN_PROGRESS, "Program rehberi hazırlanıyor...", -1f)
        var current = playlistRepository.getPlaylists().find { it.id == targetPlaylistId } ?: playlist
        val discovered = headerEpgUrl?.trim().orEmpty()
        if (current.epgUrl.isBlank() && discovered.isNotEmpty()) {
            current = current.copy(epgUrl = discovered)
            playlistRepository.update(current)
        }
        val epgDetail = if (current.epgUrl.isBlank()) {
            "Bu listede program rehberi yok"
        } else if (!epgDownloadEnabled.value) {
            "Program rehberi indirme kapalı"
        } else {
            var ok = try {
                epgRepository.syncIfNeeded(force = true, xmltvUrl = current.epgUrl)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("MainViewModel", "M3U program rehberi indirilemedi (${e.javaClass.simpleName})")
                false
            }
            // Kayıtlı rehber adresi eskimiş olabilir (şifre ya da sağlayıcı değişti): listenin şimdiki adresi denenir.
            // Kayıt değiştirilmez; kullanıcının yazdığı adres geçici bir hatada kaybolmasın
            if (!ok && discovered.isNotEmpty() && discovered != current.epgUrl) {
                ok = try {
                    epgRepository.syncIfNeeded(force = true, xmltvUrl = discovered)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.w("MainViewModel", "Listedeki program rehberi indirilemedi (${e.javaClass.simpleName})")
                    false
                }
            }
            if (ok) {
                epgCache.refreshFromDatabase()
                "Program rehberi hazır"
            } else {
                "Program rehberi şu an alınamadı"
            }
        }
        updateStep(4, SyncStepStatus.COMPLETED, epgDetail, 1f)

        if (playlistRepository.getActivePlaylistId() != targetPlaylistId) return

        repository.clearCache()
        repository.optimizeAndPreload()
        universalLiveResults.value = emptyList()
        universalVodResults.value = emptyList()
        universalSeriesResults.value = emptyList()
        universalProgramResults.value = emptyList()
        val activeUniversalQuery = universalSearchQuery.value
        if (activeUniversalQuery.isNotBlank()) {
            setUniversalSearchQuery(activeUniversalQuery)
        }

        val nowStr = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        preferences.setPlaylistSynced(true, nowStr, playlistId = targetPlaylistId)
        playlistRepository.markSynced(targetPlaylistId, nowStr)
        markFullSyncDone(targetPlaylistId)
        if (background) {
            loadAccountContentCounts()
        } else {
            withContext(Dispatchers.Main) { loadContentAfterSetup() }
        }

        playlistSyncState.value = playlistSyncState.value.copy(
            isSyncing = false,
            isCompleted = true,
            currentStepIndex = 4
        )

        if (background) {
            isBackgroundSyncRun = false
            if (isAutoSyncRun) {
                isAutoSyncRun = false
                return
            }
            backgroundSyncStatus.value = BackgroundSyncStatus.DONE
            kotlinx.coroutines.delay(3000)
            if (backgroundSyncStatus.value == BackgroundSyncStatus.DONE) {
                backgroundSyncStatus.value = BackgroundSyncStatus.HIDDEN
            }
            return
        }

        kotlinx.coroutines.delay(1500)
        withContext(Dispatchers.Main) {
            if (_currentScreen.value == Screen.PlaylistSync) {
                navigateTo(Screen.Home, addToBackStack = false)
            }
        }
    }

    // Güncelleme başka iş parçacığından durdurulabilir: durum oku-yaz yarışına girmeden değişir,
    // durdurulan güncellemenin son ilerleme bilgisi durumu yeniden "sürüyor"a çeviremez.
    private fun updateStep(stepNumber: Int, status: SyncStepStatus, detail: String, progress: Float) {
        playlistSyncState.update { state ->
            if (!state.isSyncing) return@update state
            state.copy(
                currentStepIndex = stepNumber,
                steps = state.steps.map { s ->
                    if (s.stepNumber == stepNumber) s.copy(status = status, detailText = detail, progress = progress) else s
                }
            )
        }
    }

    private fun failStep(stepNumber: Int, error: String) {
        playlistSyncState.update { state ->
            state.copy(
                isSyncing = false,
                failedStepIndex = stepNumber,
                errorMessage = error,
                steps = state.steps.map { s ->
                    if (s.stepNumber == stepNumber) s.copy(status = SyncStepStatus.FAILED, errorMessage = error) else s
                }
            )
        }
        if (isBackgroundSyncRun) {
            isBackgroundSyncRun = false
            if (isAutoSyncRun) {
                isAutoSyncRun = false
                autoSyncResume = null
                autoSyncFailedAtMs = SystemClock.elapsedRealtime()
                autoSyncFailures++
                autoSyncStoppedByUser = false
                // Şerit çıkmaz ama Ayarlar'daki liste satırı nedenini yazar ve kaldığı yerden sürdürmeyi önerir
                canResumePlaylistUpdate.value = true
            } else {
                hideBannerLater(BackgroundSyncStatus.FAILED)
            }
        } else if (_currentScreen.value != Screen.PlaylistSync) {
            // "Arayüze geç" ile çıkıldı: hata kurulum ekranında görülmez, şerit ve Ayarlar bildirir
            hideBannerLater(BackgroundSyncStatus.FAILED)
        }
    }

    /** Yalnız uygulama açılışında çağrılır: "Son kanalla başla" açıksa son kanalı oynatır. */
    private fun checkAndAutoStartLastChannel() {
        viewModelScope.launch {
            if (!preferences.autoStartLastChannelFlow.first()) return@launch
            showProfileSelect.first { !it } // Son kanal, seçilen profilin son kanalıdır
            val lastStreamId = preferences.lastPlayedStreamIdFlow.first()
            if (lastStreamId <= 0) return@launch
            val channel = withContext(Dispatchers.IO) {
                repository.database?.liveDao()?.getStreamById(lastStreamId)?.toModel()
            } ?: return@launch
            // Kilitli kategorideki kanal açılışta kendiliğinden oynamaz
            val categories = kotlinx.coroutines.withTimeoutOrNull(2_000L) { liveCategories.first { it.isNotEmpty() } }
                ?: return@launch
            val blocked = AdultFilter.blockedIds(
                categories.map { it.categoryId to it.categoryName }, hiddenCategories.value, isParentalUnlocked.value
            )
            if (channel.categoryId in blocked) return@launch
            if (deviceMode.value == com.tivimax.player.util.DeviceMode.TV) {
                setSelectedHomeTab(com.tivimax.player.ui.main.HomeTab.LIVE_TV)
            }
            playLiveChannel(channel)
        }
    }

    private fun loadAllCategories() {
        loadLiveCategories()
        loadVodCategories()
        loadSeriesCategories()
    }

    /** İlk kurulum bitince: kullanıcı arayüze çoktan geçtiyse seçtiği kategoriler sıfırlanmaz. */
    private fun loadContentAfterSetup() {
        if (_currentScreen.value == Screen.PlaylistSync) {
            loadInitialData()
        } else {
            loadAllCategories()
            loadAccountContentCounts()
        }
    }

    fun loadInitialData() {
        loadLiveCategories()
        loadLiveStreams("all")
        loadVodCategories()
        loadVodStreams("all")
        loadSeriesCategories()
        loadSeriesStreams("all")
        loadAccountContentCounts()
    }

    /**
     * Bir türde içerik olduğu an (açılışta ya da içerik sonradan gelince) kategorisiz olup olmadığına bakar;
     * kategorisizse [mark] çağrılır ve içerik süzgeci kategori beklemeden açılır.
     */
    private suspend fun watchCategoryLessContent(
        hasContent: Flow<Boolean>,
        streamCount: suspend (AppDatabase) -> Int,
        categoryIds: suspend (AppDatabase) -> List<String>,
        mark: () -> Unit
    ) {
        hasContent.distinctUntilChanged()
            .catch { e -> Log.w("MainViewModel", "Kategorisiz içerik izlemesi başarısız (${e.javaClass.simpleName})") }
            .collect { exists ->
                if (exists && hasContentWithoutCategories(streamCount, categoryIds)) mark()
            }
    }

    /**
     * Bu türde kategorisi olmayan içerik var mı?
     * Varsa beklenecek kategori yoktur; içerik süzgeci açılır (yalnız gizlenenler engellenir). Yoksa süzgeç kapalı
     * kalır: içerik kategorileriyle birlikte ya da onlardan sonra yazılır ve kategoriler okunmadan gösterilmez.
     * Önce içerik, sonra kategoriler sayılır: araya giren yazma ikisini birlikte getirdiği için kategori dolu görünür.
     */
    private suspend fun hasContentWithoutCategories(
        streamCount: suspend (AppDatabase) -> Int,
        categoryIds: suspend (AppDatabase) -> List<String>
    ): Boolean = withContext(Dispatchers.IO) {
        val db = repository.activeDbFlow.value ?: return@withContext false
        try {
            streamCount(db) > 0 && categoryIds(db).isEmpty()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("MainViewModel", "Kategorisiz içerik denetimi başarısız (${e.javaClass.simpleName})")
            false
        }
    }

    fun loadLiveCategories() {
        liveCategoriesJob?.cancel()
        val epoch = sessionEpoch.value
        liveCategoriesJob = viewModelScope.launch {
            launch {
                watchCategoryLessContent(
                    repository.hasLiveStreamsFlow(),
                    { it.liveDao().getTotalStreamCount() },
                    { it.liveDao().getAllCategoryIds() }
                ) { categoryAccess.markLiveCategoryLess(epoch) }
            }
            repository.getLiveCategoriesFlow()
                .catch { e -> Log.w("MainViewModel", "Live categories flow error", e) }
                .collect { cats ->
                    if (cats.isNotEmpty()) {
                        val totalLive = cats.sumOf { it.itemCount }
                        val allCat = LiveCategory(categoryId = "all", categoryName = "Tüm kanallar", itemCount = totalLive)
                        liveCategories.value = listOf(allCat) + cats
                    }
                }
        }
    }

    fun setLiveSearchQuery(query: String) {
        liveSearchQuery.value = query
    }

    fun setVodSearchQuery(query: String) {
        vodSearchQuery.value = query
    }

    fun setSeriesSearchQuery(query: String) {
        seriesSearchQuery.value = query
    }

    fun loadLiveStreams(categoryId: String = "all", forceRefresh: Boolean = false) {
        selectedLiveCategory.value = categoryId
        liveStreamJob?.cancel()
        liveLoadFailed.value = false
        liveStreamJob = viewModelScope.launch {
            val countInDb = withContext(Dispatchers.IO) {
                if (categoryId == "all" || categoryId == "favorites" || categoryId == "recents" ||
                    com.tivimax.player.ui.live.groups.LiveGroups.isGroupCategory(categoryId)) {
                    repository.database?.liveDao()?.getTotalStreamCount() ?: 0
                } else {
                    repository.database?.liveDao()?.getStreamCountByCategory(categoryId) ?: 0
                }
            }

            if (countInDb == 0 || forceRefresh) {
                liveLoading.value = true
                try {
                    repository.fetchAndSaveLiveStreams(
                        if (categoryId == "all" || categoryId == "favorites" || categoryId == "recents" ||
                            com.tivimax.player.ui.live.groups.LiveGroups.isGroupCategory(categoryId)) null else categoryId
                    ).onFailure { e ->
                        Log.w("MainViewModel", "Live streams load failed (${e.javaClass.simpleName})")
                        liveLoadFailed.value = true
                    }
                } finally {
                    liveLoading.value = false
                }
            }
        }
    }

    fun loadVodCategories() {
        vodCategoriesJob?.cancel()
        val epoch = sessionEpoch.value
        vodCategoriesJob = viewModelScope.launch {
            launch {
                watchCategoryLessContent(
                    repository.hasVodStreamsFlow(),
                    { it.vodDao().getTotalStreamCount() },
                    { it.vodDao().getAllCategoryIds() }
                ) { categoryAccess.markVodCategoryLess(epoch) }
            }
            repository.getVodCategoriesFlow()
                .catch { e -> Log.w("MainViewModel", "Vod categories flow error", e) }
                .collect { cats ->
                    if (cats.isNotEmpty()) {
                        val totalVod = cats.sumOf { it.itemCount }
                        val allCat = VodCategory(categoryId = "all", categoryName = "Tüm filmler", itemCount = totalVod)
                        vodCategories.value = listOf(allCat) + cats
                    }
                }
        }
    }

    fun loadVodStreams(categoryId: String = "all", forceRefresh: Boolean = false) {
        selectedVodCategory.value = categoryId
        vodStreamJob?.cancel()
        vodLoadFailed.value = false
        // Hazır grupların sunucuda karşılığı yoktur; içerikleri kayıtlı listeden gelir
        if (CatalogGroups.isGroup(categoryId)) return
        vodStreamJob = viewModelScope.launch {
            val countInDb = withContext(Dispatchers.IO) {
                if (categoryId == "all") repository.database?.vodDao()?.getTotalStreamCount() ?: 0
                else repository.database?.vodDao()?.getStreamCountByCategory(categoryId) ?: 0
            }

            if (countInDb == 0 || forceRefresh) {
                vodLoading.value = true
                try {
                    repository.fetchAndSaveVodStreams(if (categoryId == "all") null else categoryId)
                        .onFailure { e ->
                            Log.w("MainViewModel", "Vod streams load failed (${e.javaClass.simpleName})")
                            vodLoadFailed.value = true
                        }
                } finally {
                    vodLoading.value = false
                }
            }
        }
    }

    fun loadVodDetail(vod: VodStream) {
        vodDetailJob?.cancel()
        detailPrefetchJob?.cancel()
        val cached = vodInfoCache[vod.streamId]
        // Önbellekte varsa detay ekranı boş/yükleniyor görünmeden doğrudan dolu açılır
        currentVodDetail.value = cached?.response
        currentVodDetailFailed.value = false
        navigateTo(Screen.VodDetail(vod))
        if (cached?.enriched == true) return
        val isDetailWaiting = { isOpenOrBehind { (it as? Screen.VodDetail)?.vodStream?.streamId == vod.streamId } }
        vodDetailJob = viewModelScope.launch {
            val res = cached?.response
                ?: repository.getVodInfo(vod.streamId).getOrElse { e ->
                    Log.w("MainViewModel", "Vod detail load failed (${e.javaClass.simpleName})")
                    if (isDetailWaiting()) currentVodDetailFailed.value = true
                    return@launch
                }
            vodInfoCache[vod.streamId] = CachedVodInfo(res, enriched = false)
            if (!isDetailWaiting()) return@launch
            currentVodDetail.value = res
            // TMDb Smart Scraper Entegrasyonu (Afiş, Fragman, Oyuncu Kadrosu ve IMDb Puanı)
            val enrichedInfo = com.tivimax.player.data.network.TmdbScraper.fetchEnrichedVodInfo(vod.name, res.info)
            val finalRes = if (enrichedInfo != null) res.copy(info = enrichedInfo) else res
            vodInfoCache[vod.streamId] = CachedVodInfo(finalRes, enriched = true)
            if (enrichedInfo != null && isDetailWaiting()) {
                currentVodDetail.value = finalRes
            }
        }
    }

    /** TV: afişe odaklanıldığında film bilgisini sessizce önceden çeker; OK'a basınca detay hazır açılır. */
    fun prefetchVodDetail(vod: VodStream) {
        if (isDemoMode || lightMode.value) return
        vodInfoCache[vod.streamId]?.let { cached ->
            detailPrefetchJob?.cancel()
            cached.response.info?.let { focusedVodInfo.value = vod.streamId to it }
            return
        }
        detailPrefetchJob?.cancel()
        detailPrefetchJob = viewModelScope.launch {
            delay(DETAIL_PREFETCH_DWELL_MS)
            repository.getVodInfo(vod.streamId).onSuccess { res ->
                if (!vodInfoCache.containsKey(vod.streamId)) {
                    vodInfoCache[vod.streamId] = CachedVodInfo(res, enriched = false)
                }
                res.info?.let { focusedVodInfo.value = vod.streamId to it }
            }
        }
    }

    /** TV: dizi afişine odaklanıldığında sezon/bölüm bilgisini sessizce önceden çeker. */
    fun prefetchSeriesDetail(series: SeriesStream) {
        if (isDemoMode || lightMode.value || seriesInfoCache.containsKey(series.seriesId)) return
        detailPrefetchJob?.cancel()
        detailPrefetchJob = viewModelScope.launch {
            delay(DETAIL_PREFETCH_DWELL_MS)
            repository.getSeriesInfo(series.seriesId).onSuccess { info ->
                if (!seriesInfoCache.containsKey(series.seriesId)) {
                    seriesInfoCache[series.seriesId] = info
                }
            }
        }
    }

    fun loadSeriesCategories() {
        seriesCategoriesJob?.cancel()
        val epoch = sessionEpoch.value
        seriesCategoriesJob = viewModelScope.launch {
            launch {
                watchCategoryLessContent(
                    repository.hasSeriesStreamsFlow(),
                    { it.seriesDao().getTotalStreamCount() },
                    { it.seriesDao().getAllCategoryIds() }
                ) { categoryAccess.markSeriesCategoryLess(epoch) }
            }
            repository.getSeriesCategoriesFlow()
                .catch { e -> Log.w("MainViewModel", "Series categories flow error", e) }
                .collect { cats ->
                    if (cats.isNotEmpty()) {
                        val totalSeries = cats.sumOf { it.itemCount }
                        val allCat = SeriesCategory(categoryId = "all", categoryName = "Tüm diziler", itemCount = totalSeries)
                        seriesCategories.value = listOf(allCat) + cats
                    }
                }
        }
    }

    fun loadSeriesStreams(categoryId: String = "all", forceRefresh: Boolean = false) {
        selectedSeriesCategory.value = categoryId
        seriesStreamJob?.cancel()
        seriesLoadFailed.value = false
        // Hazır grupların sunucuda karşılığı yoktur; içerikleri kayıtlı listeden gelir
        if (CatalogGroups.isGroup(categoryId)) return
        seriesStreamJob = viewModelScope.launch {
            val countInDb = withContext(Dispatchers.IO) {
                if (categoryId == "all") repository.database?.seriesDao()?.getTotalStreamCount() ?: 0
                else repository.database?.seriesDao()?.getStreamCountByCategory(categoryId) ?: 0
            }

            if (countInDb == 0 || forceRefresh) {
                seriesLoading.value = true
                try {
                    repository.fetchAndSaveSeriesStreams(if (categoryId == "all") null else categoryId)
                        .onFailure { e ->
                            Log.w("MainViewModel", "Series streams load failed (${e.javaClass.simpleName})")
                            seriesLoadFailed.value = true
                        }
                } finally {
                    seriesLoading.value = false
                }
            }
        }
    }

    // Genel Arama: Kullanıcı içerik bulamadığında tüm kategorilerde arama
    fun searchAcrossAllLive(query: String) {
        setLiveSearchQuery(query)
        loadLiveStreams("all")
        selectedHomeTab.value = HomeTab.LIVE_TV
    }

    fun searchAcrossAllVod(query: String) {
        catalogFilters.movies.value = com.tivimax.player.ui.catalog.CatalogFilter()
        setVodSearchQuery(query)
        loadVodStreams("all")
        selectedHomeTab.value = HomeTab.MOVIES
    }

    fun searchAcrossAllSeries(query: String) {
        catalogFilters.series.value = com.tivimax.player.ui.catalog.CatalogFilter()
        setSeriesSearchQuery(query)
        loadSeriesStreams("all")
        selectedHomeTab.value = HomeTab.SERIES
    }

    fun loadSeriesDetail(series: SeriesStream) {
        seriesDetailJob?.cancel()
        detailPrefetchJob?.cancel()
        // Önbellekte varsa sezonlar anında gösterilir; yeni bölümler için arkada sessizce tazelenir
        val cached = seriesInfoCache[series.seriesId]
        currentSeriesInfo.value = cached
        _seriesDetailLoading.value = cached == null
        _seriesDetailError.value = null
        navigateTo(Screen.SeriesDetail(series))
        seriesDetailJob = viewModelScope.launch {
            repository.getSeriesInfo(series.seriesId)
                .onSuccess { info ->
                    seriesFollow.markSeen(series.seriesId, info)
                    seriesInfoCache[series.seriesId] = info
                    if (isOpenOrBehind { (it as? Screen.SeriesDetail)?.seriesStream?.seriesId == series.seriesId }) {
                        currentSeriesInfo.value = info
                        _seriesDetailError.value = null
                        _seriesDetailLoading.value = false
                    }
                }
                .onFailure { e ->
                    Log.w("MainViewModel", "Series detail load failed (${e.javaClass.simpleName})")
                    // Önbellekten gösterilen bilgi varsa tazeleme hatası kullanıcıya yansıtılmaz
                    if (cached != null) return@onFailure
                    if (isOpenOrBehind { (it as? Screen.SeriesDetail)?.seriesStream?.seriesId == series.seriesId }) {
                        _seriesDetailError.value = "Dizi bilgileri yüklenemedi. Tekrar dene."
                        _seriesDetailLoading.value = false
                    }
                }
        }
    }

    fun loginDemo() {
        if (!BuildConfig.DEBUG) return
        isDemoMode = true
        liveStreamsKey.value = "all" to ""
        vodStreamsKey.value = "all" to ""
        seriesStreamsKey.value = "all" to ""
        _isLoggedIn.value = true
        userInfo.value = XtreamUserInfo(
            username = "Demo Kullanıcı",
            status = "Active",
            expDate = "1893456000",
            activeCons = "1",
            maxConnections = "5"
        )

        // Mock Canlı TV Kanalları (Gerçek HLS Akışları)
        liveCategories.value = listOf(
            LiveCategory("all", "Tüm kanallar"),
            LiveCategory("spor", "Spor Kanalları"),
            LiveCategory("ulusal", "Ulusal Kanallar"),
            LiveCategory("belgesel", "Belgesel & Haber")
        )

        liveStreams.value = listOf(
            LiveStream(
                streamId = 1,
                name = "TRT 1 HD (Canlı Akış)",
                streamIcon = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e0/TRT_1_logo_2021.svg/300px-TRT_1_logo_2021.svg.png",
                directSource = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
                categoryId = "ulusal"
            ),
            LiveStream(
                streamId = 2,
                name = "beIN Sports 1 (Demo Yayın)",
                streamIcon = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/cd/BeIN_Sports_1_logo_2017.svg/320px-BeIN_Sports_1_logo_2017.svg.png",
                directSource = "https://cph-p2p-msl.akamaized.net/hls/live/200034/test/master.m3u8",
                categoryId = "spor"
            ),
            LiveStream(
                streamId = 3,
                name = "National Geographic HD",
                streamIcon = "https://upload.wikimedia.org/wikipedia/commons/thumb/6/6a/National_Geographic_Channel_logo.svg/320px-National_Geographic_Channel_logo.svg.png",
                directSource = "https://diceyk9a4044.prod.boltdns.net/v1/master/3720743114001/10b9687e-614f-4eb2-a0eb-bc283f6f1a8c/master.m3u8",
                categoryId = "belgesel"
            ),
            LiveStream(
                streamId = 4,
                name = "NASA TV 4K Canlı",
                streamIcon = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e5/NASA_logo.svg/300px-NASA_logo.svg.png",
                directSource = "https://ntv1.akamaized.net/hls/live/2014075/NASA-NTV1-HLS/master.m3u8",
                categoryId = "belgesel"
            )
        )

        // Mock VOD Filmler (Gerçek MP4 Akışları)
        vodCategories.value = listOf(
            VodCategory("all", "Tüm filmler"),
            VodCategory("aksiyon", "Aksiyon & Bilim Kurgu"),
            VodCategory("animasyon", "Animasyon & Macera")
        )

        vodStreams.value = listOf(
            VodStream(
                streamId = 101,
                name = "Big Buck Bunny (4K Ultra HD)",
                streamIcon = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/300px-Big_buck_bunny_poster_big.jpg",
                rating = "8.2",
                containerExtension = "mp4",
                categoryId = "animasyon"
            ),
            VodStream(
                streamId = 102,
                name = "Tears of Steel (Bilim Kurgu)",
                streamIcon = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ad/Tears_of_Steel_poster.jpg/300px-Tears_of_Steel_poster.jpg",
                rating = "7.8",
                containerExtension = "mp4",
                categoryId = "aksiyon"
            ),
            VodStream(
                streamId = 103,
                name = "Sintel (Macera)",
                streamIcon = "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b8/Sintel_poster.jpg/300px-Sintel_poster.jpg",
                rating = "8.0",
                containerExtension = "mp4",
                categoryId = "animasyon"
            )
        )

        // Mock Diziler
        seriesCategories.value = listOf(
            SeriesCategory("all", "Tüm diziler"),
            SeriesCategory("yerli", "Yerli Diziler")
        )

        seriesStreams.value = listOf(
            SeriesStream(
                seriesId = 201,
                name = "Kurtlar Vadisi",
                cover = "https://upload.wikimedia.org/wikipedia/tr/thumb/8/87/Kurtlar_Vadisi_Pusu.jpg/250px-Kurtlar_Vadisi_Pusu.jpg",
                rating = "8.9",
                genre = "Aksiyon, Suç"
            )
        )

        // Veritabanı açılınca ekran listeleri boş tablodan yenilenir; yazılacaklar önceden alınır
        val demoLive = liveStreams.value.map { it.toEntity() }
        val demoVod = vodStreams.value.map { it.toEntity() }
        val demoSeries = seriesStreams.value.map { it.toEntity() }
        viewModelScope.launch(Dispatchers.IO) {
            if (repository.database == null) repository.switchDatabase(AppDatabase.DEFAULT_DB_NAME)
            repository.database?.liveDao()?.insertStreams(demoLive)
            repository.database?.vodDao()?.insertStreams(demoVod)
            repository.database?.seriesDao()?.insertStreams(demoSeries)
        }

        navigateTo(Screen.Home, addToBackStack = false)
    }

    fun recordRecentChannel(channel: LiveStream) {
        val current = recentChannels.value.filter { it.streamId != channel.streamId }.toMutableList()
        current.add(0, channel)
        if (current.size > 20) current.removeAt(current.size - 1)
        recentChannels.value = current
        viewModelScope.launch(Dispatchers.IO) {
            // Ekrandaki liste kilit süzgecinden geçmiştir; kayıttaki kilitli kanallar silinmesin diye yalnız bu kanal eklenir.
            // "Son kanalla başla" TV'de gezilerek açılan kanalı da bilsin diye son kanal da burada yazılır.
            preferences.recordPlayedLiveChannel(channel.streamId)
        }
    }

    fun removeRecentChannel(streamId: Int) {
        recentChannels.value = recentChannels.value.filter { it.streamId != streamId }
        viewModelScope.launch(Dispatchers.IO) { preferences.removeRecentLiveChannel(streamId) }
    }

    fun clearRecentChannels() {
        recentChannels.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            preferences.saveRecentLiveChannels(emptyList())
        }
    }

    fun previewChannel(channel: LiveStream, recordRecent: Boolean = true) {
        tvZapJob?.cancel() // Bekleyen kanal geçişi, sonradan seçilen kanalın yerine geçmesin
        val t0 = SystemClock.elapsedRealtime()
        if (BuildConfig.DEBUG) {
            Log.d(TAG_TIMING, "[+0ms] MainViewModel.previewChannel: Başladı. streamId=${channel.streamId}, name='${channel.name}'")
        }
        val preferHls = streamFormat.value == "HLS"
        val urls = if (!channel.directSource.isNullOrBlank()) {
            listOf(channel.directSource)
        } else {
            repository.buildLiveStreamUrls(channel.streamId, preferHls)
        }
        if (BuildConfig.DEBUG) {
            val elapsed = SystemClock.elapsedRealtime() - t0
            Log.d(TAG_TIMING, "[+${elapsed}ms] MainViewModel.previewChannel: URL hazırlandı (${urls.size} adet). playWithFallbacks çağrılıyor.")
        }
        playerManager.playWithFallbacks(urls, isLive = true, t0Ms = t0)
        activePreviewChannel.value = channel
        isMiniPlayerActive.value = true
        if (recordRecent) recordRecentChannel(channel)
        loadEpgForChannel(channel.streamId)
    }

    fun closeMiniPlayer() {
        tvZapJob?.cancel()
        zapper.cancelPendingZap()
        playerManager.release()
        activePreviewChannel.value = null
        isMiniPlayerActive.value = false
    }

    fun detachMiniPlayer() {
        tvZapJob?.cancel()
        zapper.cancelPendingZap()
        activePreviewChannel.value = null
        isMiniPlayerActive.value = false
        playerManager.stopAndClear()
    }

    fun expandMiniPlayerToFullscreen() {
        // Kanal seçili kalır: tam ekranda program bilgisi yanıtı atılmaz, dönünce aynı kanal yeniden bağlanır
        val channel = activePreviewChannel.value ?: return
        isMiniPlayerActive.value = false
        val preferHls = streamFormat.value == "HLS"
        val urls = if (!channel.directSource.isNullOrBlank()) {
            listOf(channel.directSource)
        } else {
            repository.buildLiveStreamUrls(channel.streamId, preferHls)
        }
        navigateTo(
            Screen.Player(
                streamUrl = urls.firstOrNull() ?: "",
                title = channel.name,
                isLive = true,
                streamId = channel.streamId,
                categoryId = channel.categoryId
            )
        )
    }

    private var currentEpgStreamId = 0

    fun loadEpgForChannel(streamId: Int) {
        channelEpgJob?.cancel()
        // Yeni kanalın bilgisi gelene dek önceki kanalın programları görünmesin
        if (currentEpgStreamId != streamId) {
            currentEpgStreamId = streamId
            currentEpgList.value = emptyList()
        }
        channelEpgJob = viewModelScope.launch {
            fun show(list: List<EpgProgram>) {
                if (activePreviewChannel.value?.streamId == streamId) currentEpgList.value = list
            }
            // Önce toplu rehber: şu anki program oradaysa ağa hiç gidilmez
            val stored = readUpcomingPrograms(streamId)
            if (stored.isNotEmpty()) show(stored)
            if (stored.any { it.nowPlaying == 1 }) return@launch
            // Ağ hatasında ekrandaki bilgi yerinde kalır
            repository.getShortEpg(streamId).onSuccess { list -> show(list.ifEmpty { stored }) }
        }
    }

    /** Kanalın veritabanındaki şu anki ve sıradaki programları (24 saat, en çok 7); okunamazsa boş liste. */
    private suspend fun readUpcomingPrograms(streamId: Int): List<EpgProgram> = withContext(Dispatchers.IO) {
        try {
            val db = repository.database ?: return@withContext emptyList()
            val epgId = db.liveDao().getStreamById(streamId)?.epgChannelId
                ?.let { com.tivimax.player.data.epg.XmltvParser.normalizeChannelId(it) }
                ?.takeIf { it.isNotEmpty() } ?: return@withContext emptyList()
            val now = System.currentTimeMillis()
            db.epgDao().programsFor(epgId, now, now + 24L * 3600_000L)
                .take(7)
                .map { it.toEpgProgram(now) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("MainViewModel", "Sıradaki programlar okunamadı (${e.javaClass.simpleName})")
            emptyList()
        }
    }

    fun playLiveChannel(channel: LiveStream) {
        tvZapJob?.cancel()
        zapper.cancelPendingZap()
        playJob?.cancel()
        stopBackgroundSyncForPlayback(live = true)
        val t0 = SystemClock.elapsedRealtime()
        if (BuildConfig.DEBUG) {
            Log.d(TAG_TIMING, "[+0ms] MainViewModel.playLiveChannel: Başladı. streamId=${channel.streamId}, name='${channel.name}'")
        }
        val currentChannel = activePreviewChannel.value
        if (currentChannel != null && currentChannel.streamId != channel.streamId) {
            lastPlayedLiveChannel.value = currentChannel
        }
        saveCurrentVodProgressBeforeSwitch()
        currentPlayingEpisode.value = null
        recordRecentChannel(channel)
        activePreviewChannel.value = channel
        val preferHls = streamFormat.value == "HLS"
        val urls = if (!channel.directSource.isNullOrBlank()) {
            listOf(channel.directSource)
        } else {
            repository.buildLiveStreamUrls(channel.streamId, preferHls)
        }
        if (BuildConfig.DEBUG) {
            val elapsed = SystemClock.elapsedRealtime() - t0
            Log.d(TAG_TIMING, "[+${elapsed}ms] MainViewModel.playLiveChannel: URL hazırlandı (${urls.size} adet). playWithFallbacks çağrılıyor.")
        }
        playerManager.playWithFallbacks(urls, isLive = true, t0Ms = t0)
        loadEpgForChannel(channel.streamId)

        if (deviceMode.value == DeviceMode.TV) {
            if (selectedHomeTab.value != HomeTab.LIVE_TV) {
                setSelectedHomeTab(HomeTab.LIVE_TV)
            }
            tvFullScreenRequested.value = true
            if (_currentScreen.value !is Screen.Home) {
                navigateTo(Screen.Home, addToBackStack = false)
            }
        } else {
            navigateTo(
                Screen.Player(
                    streamUrl = urls.firstOrNull() ?: "",
                    title = channel.name,
                    isLive = true,
                    streamId = channel.streamId,
                    categoryId = channel.categoryId
                )
            )
        }
    }

    // ============================================================================
    // G-061: GERİ İZLEME (arşivi olan kanalda bitmiş programı izleme)
    // ============================================================================

    /** Oynatıcıda açık olan geri izleme: rozet, "Canlıya dön" ve ilerleme kaydının atlanması buna bakar. */
    data class CatchupSession(
        val channel: LiveStream,
        val programTitle: String,
        val startMs: Long,
        val endMs: Long
    )

    val catchupSession = MutableStateFlow<CatchupSession?>(null)

    /** Rehber ızgarası için bitmiş programlar (kanal → programlar), veritabanındaki toplu rehberden. */
    val pastProgramsMap = MutableStateFlow<Map<Int, List<EpgProgram>>>(emptyMap())
    private val pastProgramsLoadedAt = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val pastProgramsLoadedFrom = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    /** Süren geçmiş program okumaları; liste değişince hepsi birden iptal edilir. */
    private val pastProgramsJobs = SupervisorJob(viewModelScope.coroutineContext[Job])

    fun isCatchupAvailable(channel: LiveStream, program: EpgProgram, nowMs: Long = System.currentTimeMillis()): Boolean =
        channel.directSource.isNullOrBlank() &&
            com.tivimax.player.data.epg.CatchupUrl.isAvailable(
                tvArchive = channel.tvArchive,
                tvArchiveDurationDays = channel.tvArchiveDuration,
                startMs = program.startTimestamp * 1000L,
                endMs = program.stopTimestamp * 1000L,
                nowMs = nowMs
            )

    /** Kanalın veritabanındaki bitmiş programları ([fromMs], [toMs]) aralığıyla çakışanlar, başlangıca göre sıralı). */
    private suspend fun readPastPrograms(streamId: Int, fromMs: Long, nowMs: Long, toMs: Long = nowMs): List<EpgProgram> {
        val db = repository.database ?: return emptyList()
        val epgId = db.liveDao().getStreamById(streamId)?.epgChannelId
            ?.let { com.tivimax.player.data.epg.XmltvParser.normalizeChannelId(it) }
            ?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return db.epgDao().programsFor(epgId, fromMs, toMs)
            .filter { it.endMs <= nowMs }
            .map { it.toEpgProgram(nowMs) }
    }

    /**
     * TV rehber ızgarası: görünen kanalların [fromMs]'den bu yana bitmiş programlarını yükler (10 dk'da bir tazelenir).
     * Arşivli kanallarda rehber günlerce geriye gidebildiği için yalnızca ekrandaki pencere (+1 saat pay) okunur;
     * pencere değişince yeniden okunur.
     */
    fun loadPastPrograms(streamIds: List<Int>, fromMs: Long = System.currentTimeMillis() - 6L * 3600_000L) {
        val now = System.currentTimeMillis()
        val from = fromMs - 3600_000L
        val ids = streamIds.distinct().filter { id ->
            id > 0 && (now - (pastProgramsLoadedAt[id] ?: 0L) > 10L * 60_000L || pastProgramsLoadedFrom[id] != from)
        }
        if (ids.isEmpty()) return
        ids.forEach { pastProgramsLoadedAt[it] = now; pastProgramsLoadedFrom[it] = from }
        viewModelScope.launch(Dispatchers.IO + pastProgramsJobs) {
            val loaded = HashMap<Int, List<EpgProgram>>()
            for (id in ids) {
                try {
                    // Pencere 3 saat; geçmişte en çok pencerenin sonuna kadar (şimdiden ileri gerek yok)
                    val list = readPastPrograms(id, from, now, toMs = minOf(now, from + 5L * 3600_000L))
                    if (list.isNotEmpty()) loaded[id] = list
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    pastProgramsLoadedAt.remove(id)
                    Log.w("Catchup", "Geçmiş programlar okunamadı (${e.javaClass.simpleName})")
                }
            }
            if (loaded.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                pastProgramsMap.update { current ->
                    val next = LinkedHashMap(current)
                    loaded.forEach { (k, v) -> next.remove(k); next[k] = v }
                    while (next.size > 200) next.remove(next.keys.first())
                    next
                }
            }
        }
    }

    /** Telefon program sayfası: kanalın arşivden izlenebilir programları, en yenisi önce. */
    suspend fun archiveProgramsFor(channel: LiveStream): List<EpgProgram> = withContext(Dispatchers.IO) {
        if (channel.tvArchive != 1 || channel.tvArchiveDuration <= 0 || !channel.directSource.isNullOrBlank()) {
            return@withContext emptyList()
        }
        val now = System.currentTimeMillis()
        try {
            // Rehber arşivli kanalda arşiv süresi kadar (en çok 7 gün) geçmiş tutar
            val pastWindow = com.tivimax.player.data.epg.EpgWindow.pastWindowMs(channel.tvArchive, channel.tvArchiveDuration)
            readPastPrograms(channel.streamId, now - pastWindow, now)
                .filter { isCatchupAvailable(channel, it, now) }
                .sortedByDescending { it.startTimestamp }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("Catchup", "Arşiv programları okunamadı (${e.javaClass.simpleName})")
            emptyList()
        }
    }

    /** Bitmiş programı arşivden oynatır; oynatıcı film gibi davranır (sarılabilir), ilerleme ve son izlenenlere yazılmaz. */
    fun playCatchup(channel: LiveStream, program: EpgProgram) {
        val nowMs = System.currentTimeMillis()
        if (!isCatchupAvailable(channel, program, nowMs)) {
            UserMessages.show("Bu program için arşiv yok")
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastPlayActionTime < 500L) return
        lastPlayActionTime = now
        tvZapJob?.cancel()
        zapper.cancelPendingZap()
        playJob?.cancel()
        stopBackgroundSyncForPlayback()
        vodPrewarmer.cancelAll("geri izleme")

        val startMs = program.startTimestamp * 1000L
        val endMs = program.stopTimestamp * 1000L
        val programTitle = program.getDecodedTitle().ifBlank { channel.name }
        playJob = viewModelScope.launch {
            // Ağ beklenirken ekrandaki yayın sürer; önizleme ancak arşiv açılmaya hazırken kapatılır
            // Saat dilimi çoğunlukla girişten bilinir; bilinmiyorsa en çok 3 sn beklenir (istek sonraki sefer için sürer)
            val zoneRequest = viewModelScope.async { repository.getServerTimezone() }
            val zone = kotlinx.coroutines.withTimeoutOrNull(3_000L) { zoneRequest.await() }
            tvZapJob?.cancel()
            zapper.cancelPendingZap()
            isMiniPlayerActive.value = false
            activePreviewChannel.value = null
            saveCurrentVodProgressBeforeSwitch()
            currentPlayingEpisode.value = null
            playerManager.stopAndClear()
            catchupSession.value = CatchupSession(channel, programTitle, startMs, endMs)
            val urls = repository.buildCatchupUrl(channel.streamId, startMs, endMs, zone)
            playerManager.playWithFallbacks(urls, isLive = false)
            navigateTo(
                Screen.Player(
                    streamUrl = urls.firstOrNull() ?: "",
                    title = "${channel.name} · $programTitle",
                    isLive = false,
                    streamId = channel.streamId,
                    categoryId = channel.categoryId
                )
            )
        }
    }

    /** Geri izlemeden aynı kanalın canlı yayınına geçer. */
    fun returnToLiveFromCatchup() {
        val channel = catchupSession.value?.channel ?: return
        playerManager.stopAndClear()
        if (deviceMode.value != DeviceMode.TV) {
            // Telefon: canlı oynatıcı ekranı geri izleme ekranının yerine geçer (geri yığınına eklenmez)
            playLiveChannel(channel)
            return
        }
        // TV: canlı yayın tam ekran TV oynatıcısında açılır; Geri ile önceki ekrana dönülür
        playJob?.cancel()
        recordRecentChannel(channel)
        activePreviewChannel.value = channel
        val urls = if (!channel.directSource.isNullOrBlank()) {
            listOf(channel.directSource)
        } else {
            repository.buildLiveStreamUrls(channel.streamId, streamFormat.value == "HLS")
        }
        playerManager.playWithFallbacks(urls, isLive = true)
        loadEpgForChannel(channel.streamId)
        navigateTo(
            Screen.Player(
                streamUrl = urls.firstOrNull() ?: "",
                title = channel.name,
                isLive = true,
                streamId = channel.streamId,
                categoryId = channel.categoryId
            )
        )
    }

    // ============================================================================
    // G-064: PROGRAM HATIRLATICI ("Başlayınca haber ver")
    // ============================================================================

    /** Aktif liste + profilin hatırlatıcıları (başlangıca göre sıralı). */
    val programReminders = MutableStateFlow<List<com.tivimax.player.data.reminder.ProgramReminder>>(emptyList())

    /** Ekranda gösterilen uygulama içi bildirim kartı (null = yok). */
    val inAppReminder = MutableStateFlow<com.tivimax.player.data.reminder.ProgramReminder?>(null)

    /** Android 13+ bildirim izni isteği (MainActivity dinler). Reddedilirse yalnız uygulama içi kart kullanılır. */
    val notificationPermissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var notificationPermissionAsked = false

    init {
        // Liste/profil değişince hatırlatıcılar okunur, eskiler temizlenir, alarmlar (yeniden başlatma sonrası da) kurulur
        viewModelScope.launch {
            preferences.programRemindersJsonFlow.distinctUntilChanged().collect { json ->
                val now = System.currentTimeMillis()
                val stored = com.tivimax.player.data.reminder.ReminderRules.fromJson(json)
                val pruned = com.tivimax.player.data.reminder.ReminderRules.prune(stored, now)
                programReminders.value = pruned
                if (pruned.size != stored.size) {
                    preferences.saveProgramRemindersJson(com.tivimax.player.data.reminder.ReminderRules.toJson(pruned))
                }
                withContext(Dispatchers.Default) {
                    com.tivimax.player.data.reminder.ReminderScheduler.scheduleAll(getApplication(), pruned, now)
                }
            }
        }
        viewModelScope.launch {
            com.tivimax.player.data.reminder.ReminderEvents.events.collect { inAppReminder.value = it }
        }
    }

    fun hasReminder(streamId: Int, startMs: Long): Boolean =
        programReminders.value.any { it.streamId == streamId && it.startMs == startMs }

    /** Gelecekteki programa hatırlatıcı kurar; varsa kaldırır. */
    fun toggleProgramReminder(channel: LiveStream, program: EpgProgram) {
        val startMs = program.startTimestamp * 1000L
        val now = System.currentTimeMillis()
        if (!com.tivimax.player.data.reminder.ReminderRules.canRemind(startMs, now)) return
        val reminder = com.tivimax.player.data.reminder.ProgramReminder(
            streamId = channel.streamId,
            channelName = channel.name,
            title = program.getDecodedTitle().ifBlank { channel.name },
            startMs = startMs,
            endMs = program.stopTimestamp * 1000L,
            playlistId = activePlaylist.value?.id.orEmpty()
        )
        val context = getApplication<Application>()
        val current = programReminders.value
        val existing = current.firstOrNull { it.key == reminder.key }
        val next: List<com.tivimax.player.data.reminder.ProgramReminder>
        if (existing != null) {
            next = com.tivimax.player.data.reminder.ReminderRules.remove(current, existing.key)
            com.tivimax.player.data.reminder.ReminderScheduler.cancel(context, existing)
            UserMessages.show("Hatırlatma kaldırıldı")
        } else {
            val added = com.tivimax.player.data.reminder.ReminderRules.add(current, reminder, now)
            if (added == null) {
                UserMessages.show("En fazla 100 hatırlatıcı kurulabilir")
                return
            }
            next = added
            com.tivimax.player.data.reminder.ReminderScheduler.schedule(context, reminder, now)
            UserMessages.show("Hatırlatıcı kuruldu")
            // İlk hatırlatıcıda bildirim izni istenir (Android 13+); oturum başına bir kez
            if (current.isEmpty() && !notificationPermissionAsked &&
                !com.tivimax.player.data.reminder.ReminderScheduler.hasNotificationPermission(context)
            ) {
                notificationPermissionAsked = true
                notificationPermissionRequests.tryEmit(Unit)
            }
        }
        programReminders.value = next
        viewModelScope.launch {
            preferences.saveProgramRemindersJson(com.tivimax.player.data.reminder.ReminderRules.toJson(next))
        }
    }

    fun dismissInAppReminder() {
        inAppReminder.value = null
    }

    /** Uygulama içi karttaki "İzle": kanalın canlı yayını. */
    fun watchReminder(reminder: com.tivimax.player.data.reminder.ProgramReminder) {
        inAppReminder.value = null
        openReminderChannel(reminder.streamId, reminder.playlistId, waitForHome = false)
    }

    /**
     * Bildirime dokunulunca (ya da karttan) kanalı oynatır. Soğuk açılışta ana ekran hazır olana kadar bekler.
     * Kanal bu listede yoksa (liste değişmiş) uygulama yalnızca açılır.
     * [playlistId] eski kayıtlarda boştur; o zaman liste denetimi yapılmaz.
     */
    fun openReminderChannel(streamId: Int, playlistId: String = "", waitForHome: Boolean = true) {
        if (streamId <= 0) return
        viewModelScope.launch {
            if (waitForHome) {
                kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                    currentScreen.first {
                        it is Screen.Home || it is Screen.Player || it is Screen.VodDetail ||
                            it is Screen.SeriesDetail || it is Screen.Search
                    }
                } ?: return@launch
            }
            if (playlistId.isNotEmpty() && playlistId != playlistRepository.getActivePlaylist()?.id) {
                UserMessages.show("Bu hatırlatıcı başka bir listeye ait")
                return@launch
            }
            val channel = try {
                withContext(Dispatchers.IO) { repository.database?.liveDao()?.getStreamById(streamId)?.toModel() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("ProgramReminder", "Kanal bulunamadı (${e.javaClass.simpleName})")
                null
            } ?: return@launch
            showProfileSelect.first { !it }
            val categories = kotlinx.coroutines.withTimeoutOrNull(5_000L) { liveCategories.first { it.isNotEmpty() } }
                ?: return@launch
            if (channel.categoryId in blockedIdsNow(categories.map { it.categoryId to it.categoryName })) {
                UserMessages.show("Bu kanal kilitli")
                return@launch
            }
            playLiveChannel(channel)
        }
    }

    fun startDualView(channel: LiveStream) {
        stopBackgroundSyncForPlayback(live = true)
        val preferHls = streamFormat.value == "HLS"
        val urls = if (!channel.directSource.isNullOrBlank()) {
            listOf(channel.directSource)
        } else {
            repository.buildLiveStreamUrls(channel.streamId, preferHls)
        }
        if (!urls.firstOrNull().isNullOrBlank()) {
            playerManager.startDualView(urls, channel.name)
        }
    }

    // G-037: TV'de hızlı kanal değiştirme — bilgi hemen değişir, bağlantı son kanal için kurulur
    private var tvZapJob: Job? = null

    private var lastTvZapAt = 0L

    private fun scheduleTvZap(channel: LiveStream) {
        val now = SystemClock.elapsedRealtime()
        // Tek basışta kanal çabuk açılır; art arda basarken yalnız durulan kanala bağlanılır
        val waitMs = if (now - lastTvZapAt < 700L) 450L else 220L
        lastTvZapAt = now
        // Bekleyen geçiş varken yayın zaten durdu; her basışta oynatıcıyı yeniden durdurmak kasmaya yol açıyordu
        val isAlreadyStopped = tvZapJob?.isActive == true
        activePreviewChannel.value = channel
        tvZapJob?.cancel()
        // Çoklu ekranda durdurmak ikinci ekranı da kapatır; ana ekran previewChannel ile zaten yenilenir
        if (!isAlreadyStopped && !playerManager.isDualViewActive.value) playerManager.stopAndClear()
        tvZapJob = viewModelScope.launch {
            delay(waitMs)
            previewChannel(channel)
        }
    }

    // G-047: Dizi detayında son seçilen sezon (dizi kimliği → sezon). Uygulama açıkken hatırlanır.
    val lastSelectedSeasonBySeries = mutableMapOf<Int, String>()

    /** TV: listeden açılan bölüm (dizi → bölüm kimliği); oynatıcıdan dönünce odak ona verilir. */
    var returnToEpisode: Pair<Int, String>? = null

    // G-046: TV'de hata ekranında OK → aynı kanalı baştan aç
    fun retryLiveChannel(channel: LiveStream) {
        tvZapJob?.cancel()
        playerManager.stopAndClear()
        previewChannel(channel)
    }

    // G-045: TV kanal listesinde (◀) gezinirken kanalı OK'a basmadan aç.
    // Hızlı gezinmede sadece en son durulan kanala bağlanılır (scheduleTvZap ile aynı bekleme).
    fun tvGuidePreviewChannel(channel: LiveStream) {
        if (activePreviewChannel.value?.streamId == channel.streamId) return
        scheduleTvZap(channel)
    }

    private var lastPlayActionTime = 0L

    /**
     * Oynatıcıda film/bölüm açıkken başka bir film/bölüme geçilirse (sonraki bölüm, bölüm listesi),
     * eskisinin son konumu kaydedilir; stopAndClear konumu sıfırladığı için sonra kaydedilemez.
     */
    private fun saveCurrentVodProgressBeforeSwitch() {
        val screen = currentScreen.value as? Screen.Player ?: return
        if (screen.isLive || screen.streamId <= 0) return
        val pos = playerManager.currentPosition.value
        if (pos > 0L) saveWatchProgress(screen.streamId, pos, playerManager.duration.value)
    }

    fun playVod(vod: VodStream, resume: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPlayActionTime < 500L) return
        lastPlayActionTime = now
        tvZapJob?.cancel()
        zapper.cancelPendingZap()
        playJob?.cancel()
        stopBackgroundSyncForPlayback()
        vodPrewarmer.cancelAll("oynat basıldı")
        val t0 = SystemClock.elapsedRealtime()
        if (BuildConfig.DEBUG) {
            Log.d(TAG_TIMING, "[+0ms] MainViewModel.playVod: Başladı. streamId=${vod.streamId}, name='${vod.name}', ext='${vod.containerExtension}', resume=$resume")
        }
        isMiniPlayerActive.value = false
        activePreviewChannel.value = null
        saveCurrentVodProgressBeforeSwitch()
        currentPlayingEpisode.value = null
        catchupSession.value = null
        playerManager.stopAndClear()
        playJob = viewModelScope.launch {
            var startPos = 0L
            if (resume) {
                val progress = preferences.getWatchProgress(vod.streamId)
                startPos = if (progress != null && !progress.isWatched) progress.positionMs else 0L
            }
            if (BuildConfig.DEBUG) {
                val elapsed = SystemClock.elapsedRealtime() - t0
                Log.d(TAG_TIMING, "[+${elapsed}ms] MainViewModel.playVod: DataStore okuma tamamlandı. startPositionMs=$startPos. playWithFallbacks çağrılıyor.")
            }
            val urls = if (BuildConfig.DEBUG && isDemoMode) {
                when (vod.streamId) {
                    101 -> listOf("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4")
                    102 -> listOf("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4")
                    103 -> listOf("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4")
                    else -> repository.buildVodStreamUrls(vod.streamId, vod.containerExtension)
                }
            } else {
                withContext(Dispatchers.IO) { repository.buildVodStreamUrls(vod.streamId, vod.containerExtension) }
            }
            playerManager.playWithFallbacks(urls, isLive = false, startPositionMs = startPos, t0Ms = t0)
            navigateTo(
                Screen.Player(
                    streamUrl = urls.firstOrNull() ?: "",
                    title = vod.name,
                    isLive = false,
                    streamId = vod.streamId,
                    startPositionMs = startPos
                )
            )
        }
    }

    /**
     * Ana sayfadaki "Devam et" kartından bölümü kaldığı yerden açar. Dizi bilgisi bellekte yoksa bölüm
     * beklemeden oynar; bilgi arkadan alınır ve gelince oynatıcıya ulaşır ("sonraki bölüm" o zaman çalışır).
     */
    fun resumeEpisode(ref: EpisodeRef, series: SeriesStream) {
        // Kart dizi sayfasını atlar: kilit burada bir kez daha sorulur, kilitliyse sessizce ana sayfada kalınır
        val blockedNow = AdultFilter.blockedIds(
            seriesCategories.value.map { it.categoryId to it.categoryName }, hiddenCategories.value, isParentalUnlocked.value
        )
        if (!canResumeEpisode(series, seriesContentFilter.value, blockedNow)) return
        val cached = seriesInfoCache[series.seriesId]
        val episode = cached?.episodes?.values?.flatten()?.firstOrNull { it.id == ref.episodeId } ?: ref.toEpisode()
        playSeriesEpisode(episode, series.name, resume = true, series = series)
        if (cached != null) return
        // Aynı dizinin bilgisi zaten isteniyorsa ikinci istek atılmaz
        resumeInfoJob?.let { (id, job) -> if (id == series.seriesId && job.isActive) return }
        resumeInfoJob?.second?.cancel()
        val epoch = sessionEpoch.value
        resumeInfoJob = series.seriesId to viewModelScope.launch {
            repository.getSeriesInfo(series.seriesId)
                .onSuccess { info ->
                    if (sessionEpoch.value != epoch) return@onSuccess
                    seriesInfoCache[series.seriesId] = info
                    // Bölüm hâlâ oynuyorsa bilgi oynatıcıya da ulaşsın
                    if (currentPlayingEpisode.value?.first?.id == ref.episodeId && containsEpisode(info, ref.episodeId)) {
                        currentSeriesInfo.value = info
                    }
                }
                .onFailure { e -> Log.w("MainViewModel", "Resume series info failed (${e.javaClass.simpleName})") }
        }
    }

    /** Bölümün dizisini kaydeder; ana sayfa "Devam et" rafı bölümü uygulama kapanıp açıldıktan sonra da bulur. */
    private fun saveEpisodeRef(episode: SeriesEpisode) {
        val seriesId = currentEpisodeSeriesId ?: return
        seriesFollow.markSeen(seriesId)
        val streamId = episode.id.toIntOrNull() ?: return
        val ref = EpisodeRef(
            episodeId = episode.id,
            seriesId = seriesId,
            season = episode.season,
            episodeNum = episode.episodeNum,
            title = episode.title,
            ext = episode.containerExtension,
            image = episode.info?.movieImage?.takeIf { it.isNotBlank() }
        )
        viewModelScope.launch(Dispatchers.IO) { preferences.saveEpisodeRef(streamId, ref) }
    }

    /** [series] verilmezse açık dizi sayfasından alınır; oynatıcıdan geçilen bölüm aynı dizidendir. */
    fun playSeriesEpisode(episode: SeriesEpisode, seriesTitle: String, resume: Boolean = true, series: SeriesStream? = null) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPlayActionTime < 500L) return
        lastPlayActionTime = now
        tvZapJob?.cancel()
        zapper.cancelPendingZap()
        playJob?.cancel()
        stopBackgroundSyncForPlayback()
        vodPrewarmer.cancelAll("oynat basıldı")
        val t0 = SystemClock.elapsedRealtime()
        if (BuildConfig.DEBUG) {
            Log.d(TAG_TIMING, "[+0ms] MainViewModel.playSeriesEpisode: Başladı. series='$seriesTitle', episodeId=${episode.id}, S${episode.season}E${episode.episodeNum}, title='${episode.title}', ext='${episode.containerExtension}', resume=$resume")
        }
        isMiniPlayerActive.value = false
        activePreviewChannel.value = null
        saveCurrentVodProgressBeforeSwitch()
        (series ?: (currentScreen.value as? Screen.SeriesDetail)?.seriesStream)?.let { currentEpisodeSeriesId = it.seriesId }
        saveEpisodeRef(episode)
        // Bellekte başka dizinin bilgisi kalmış olabilir (detayına bakılıp dönülmüş); "sonraki bölüm" ona geçmesin
        if (!containsEpisode(currentSeriesInfo.value, episode.id)) {
            currentSeriesInfo.value = seriesInfoCache.values.firstOrNull { containsEpisode(it, episode.id) }
        }
        currentPlayingEpisode.value = Pair(episode, seriesTitle)
        catchupSession.value = null
        playerManager.stopAndClear()
        playJob = viewModelScope.launch {
            val epId = episode.id.toIntOrNull() ?: 0
            var startPos = 0L
            if (resume) {
                val progress = preferences.getWatchProgress(epId)
                startPos = if (progress != null && !progress.isWatched) progress.positionMs else 0L
            }
            if (BuildConfig.DEBUG) {
                val elapsed = SystemClock.elapsedRealtime() - t0
                Log.d(TAG_TIMING, "[+${elapsed}ms] MainViewModel.playSeriesEpisode: DataStore okuma tamamlandı. startPositionMs=$startPos. playWithFallbacks çağrılıyor.")
            }
            val urls = repository.buildSeriesStreamUrls(episode.id, episode.containerExtension)
            playerManager.playWithFallbacks(urls, isLive = false, startPositionMs = startPos, t0Ms = t0, seriesId = currentEpisodeSeriesId)
            navigateTo(
                Screen.Player(
                    streamUrl = urls.firstOrNull() ?: "",
                    title = "$seriesTitle - S${episode.season} B${episode.episodeNum}: ${episode.title}",
                    isLive = false,
                    streamId = epId,
                    startPositionMs = startPos
                )
            )
        }
    }

    fun getNextEpisode(): SeriesEpisode? {
        val (currentEp, _) = currentPlayingEpisode.value ?: return null
        val episodesMap = currentSeriesInfo.value?.episodes ?: return null
        return EpisodeOrder.next(episodesMap, currentEp.id)
    }

    fun playNextEpisode(): Boolean {
        val next = getNextEpisode() ?: return false
        val seriesTitle = currentPlayingEpisode.value?.second ?: "Dizi"
        playSeriesEpisode(next, seriesTitle, resume = false)
        return true
    }

    fun getPreviousEpisode(): SeriesEpisode? {
        val (currentEp, _) = currentPlayingEpisode.value ?: return null
        val episodesMap = currentSeriesInfo.value?.episodes ?: return null
        return EpisodeOrder.previous(episodesMap, currentEp.id)
    }

    fun playPreviousEpisode(): Boolean {
        val prev = getPreviousEpisode() ?: return false
        val seriesTitle = currentPlayingEpisode.value?.second ?: "Dizi"
        playSeriesEpisode(prev, seriesTitle, resume = false)
        return true
    }

    fun toggleFavoriteLive(streamId: String) {
        viewModelScope.launch {
            preferences.toggleFavoriteLive(streamId)
        }
    }

    fun toggleFavoriteVod(streamId: String) {
        viewModelScope.launch {
            preferences.toggleFavoriteVod(streamId)
        }
    }

    fun toggleFavoriteSeries(seriesId: String) {
        viewModelScope.launch {
            preferences.toggleFavoriteSeries(seriesId)
        }
    }

    fun setLiveSort(sort: SortOption) {
        viewModelScope.launch { preferences.setLiveSort(sort.name) }
    }

    fun setVodSort(sort: SortOption) {
        viewModelScope.launch { preferences.setVodSort(sort.name) }
    }

    fun setSeriesSort(sort: SortOption) {
        viewModelScope.launch { preferences.setSeriesSort(sort.name) }
    }

    fun setAutoSyncLive(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoSyncLive(enabled)
            playerManager.setAutoSyncLive(enabled)
        }
    }

    fun syncToLive(): Boolean {
        viewModelScope.launch {
            preferences.setLiveBufferSeconds(2)
        }
        return playerManager.syncToLive()
    }

    fun setAutoPip(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoPip(enabled)
        }
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.release()
    }
}
