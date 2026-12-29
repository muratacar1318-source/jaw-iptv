package com.tivimax.player.ui.vm

import com.tivimax.player.data.model.LiveCategory
import com.tivimax.player.data.model.SeriesCategory
import com.tivimax.player.data.model.VodCategory
import com.tivimax.player.data.preferences.CategoryKind
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.ui.AdultFilter
import com.tivimax.player.ui.ParentalPin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val NOT_CONFIRMED = -1
private const val FILTER_WAIT_MS = 3_000L

/**
 * Listeden kalkan +18 kategorileri de ekler. Güncellemede kategoriler içerikten önce okunabilir; o arada ekranda
 * duran eski içeriğin kategorisi artık listede olmadığı için süzgeçten geçerdi. Kategoriler boşalınca unutulur.
 */
internal fun withRemovedAdult(categories: Flow<List<Pair<String, String>>>): Flow<List<Pair<String, String>>> = flow {
    var adult = emptyMap<String, String>()
    categories.collect { current ->
        if (current.isEmpty()) {
            adult = emptyMap()
            emit(current)
        } else {
            val ids = current.mapTo(HashSet()) { it.first }
            val removed = adult.filterKeys { it !in ids }
            adult = removed + current.filter { it.first != "all" && AdultFilter.isAdult(it.second) }
            emit(current + removed.toList())
        }
    }
}

/**
 * İçerik süzgeci akışı: engelli kategori kimlikleri; kategoriler henüz bilinmiyorsa null.
 *
 * "Hazır mı" bilgisi ile engelli küme tek değerde tutulur. Ayrı iki akış olsalardı, arka planda birleştiren
 * liste akışları ikisini farklı anlarda görebilir, liste değişirken bir an süzgeçsiz liste yayabilirdi.
 *
 * [categoryLessAt]: türün kategorisiz olduğunun doğrulandığı oturum; yalnız [sessionEpoch] ile aynıyken geçerlidir.
 * Bu yüzden oturum sayacı veritabanı değişmeden önce artırılır: eski listenin doğrulaması yeni listeye taşınmaz.
 */
internal fun contentFilterFlow(
    categories: Flow<List<Pair<String, String>>>,
    hidden: Flow<Set<String>>,
    unlocked: Flow<Boolean>,
    categoryLessAt: Flow<Int>,
    sessionEpoch: Flow<Int>
): Flow<Set<String>?> =
    combine(withRemovedAdult(categories), hidden, unlocked, categoryLessAt, sessionEpoch) { cats, hiddenIds, isUnlocked, lessAt, epoch ->
        AdultFilter.blockedIdsOrNull(cats, hiddenIds, isUnlocked, categoryLess = lessAt == epoch)
    }

/** Açıksa Türkçe alfabeye göre (Ç, Ş, İ yerinde) sıralar; kapalıysa eldeki sıra korunur. */
internal fun <T> Comparator<T>.thenByName(enabled: Boolean, nameOf: (T) -> String): Comparator<T> {
    if (!enabled) return this
    val collator = java.text.Collator.getInstance(java.util.Locale("tr", "TR"))
    return then { a, b -> collator.compare(nameOf(a).trim(), nameOf(b).trim()) }
}

/** Kategorilerin ekranda nasıl görüneceği: gizli, sabit, kilit, sıra ve kullanıcının verdiği adlar. */
internal class CategoryDisplay(
    private val hidden: Set<String>,
    private val pinned: Set<String>,
    private val isUnlocked: Boolean,
    private val isSortedByName: Boolean,
    private val names: Map<String, String>
) {
    /** +18 kararı listedeki ada göre verilir; adı değiştirilen kategori kilitten çıkmaz. Sıralama yeni ada göredir. */
    fun <T> arrange(
        categories: List<T>,
        kind: CategoryKind,
        idOf: (T) -> String,
        nameOf: (T) -> String,
        withName: (T, String) -> T
    ): List<T> = categories
        .filter { idOf(it) == "all" || (idOf(it) !in hidden && (isUnlocked || !AdultFilter.isAdult(nameOf(it)))) }
        .map { category -> names[kind.nameKey(idOf(category))]?.let { withName(category, it) } ?: category }
        .sortedWith(
            compareByDescending<T> { idOf(it) == "all" }
                .thenByDescending { idOf(it) in pinned }
                .thenByName(isSortedByName, nameOf)
        )
}

/**
 * G-054: Ebeveyn kilidi ve kategori yönetimi (MainViewModel'den taşındı; mantık değişmedi).
 * Kategori listeleri MainViewModel'de yaşar ve kurucudan verilir (başlatma sırası için).
 */
class CategoryAccessController(
    private val scope: CoroutineScope,
    private val preferences: UserPreferences,
    private val liveCategories: StateFlow<List<LiveCategory>>,
    private val vodCategories: StateFlow<List<VodCategory>>,
    private val seriesCategories: StateFlow<List<SeriesCategory>>,
    // G-075: Aktif profil çocuk profiliyse +18 hiçbir şekilde açılmaz (tek karar noktası burası).
    isKidsProfileFlow: Flow<Boolean>,
    /** Oturum sayacı (liste değişince artar): "kategorisiz içerik" doğrulaması yalnız yapıldığı oturumda geçerlidir. */
    private val sessionEpoch: StateFlow<Int>
) {
    // Kategori Yönetimi & Ebeveyn Kilidi (MainViewModel'den taşındı)
    val hiddenCategories = preferences.lockedCategoriesFlow.stateIn(scope, SharingStarted.Eagerly, emptySet())
    val pinnedCategories = preferences.pinnedCategoriesFlow.stateIn(scope, SharingStarted.Eagerly, emptySet())
    val isKidsProfile: StateFlow<Boolean> = isKidsProfileFlow.stateIn(scope, SharingStarted.Eagerly, false)
    private val parentalUnlockedRaw = MutableStateFlow(false)
    /** Çocuk profilinde kilit açık olamaz; "açık" = kullanıcı PIN girdi VE profil çocuk değil. */
    val isParentalUnlocked: StateFlow<Boolean> = combine(parentalUnlockedRaw, isKidsProfile) { raw, kids -> raw && !kids }
        .stateIn(scope, SharingStarted.Eagerly, false)
    val parentalPin = preferences.parentalPinFlow.stateIn(scope, SharingStarted.Eagerly, "")

    // G-052: Engellenen kategori kimlikleri = kullanıcının gizledikleri ∪ (kilit kapalıyken) +18 olanlar.
    // İçerik akışları bu kümeyle süzülür; böylece "Tümü" listesi, ekran içi arama ve ana sayfa da korunur.
    val blockedLiveCategoryIds: StateFlow<Set<String>> =
        combine(liveCategories, hiddenCategories, isParentalUnlocked) { cats, hidden, unlocked ->
            AdultFilter.blockedIds(cats.map { it.categoryId to it.categoryName }, hidden, unlocked)
        }.stateIn(scope, SharingStarted.Eagerly, emptySet())
    val blockedVodCategoryIds: StateFlow<Set<String>> =
        combine(vodCategories, hiddenCategories, isParentalUnlocked) { cats, hidden, unlocked ->
            AdultFilter.blockedIds(cats.map { it.categoryId to it.categoryName }, hidden, unlocked)
        }.stateIn(scope, SharingStarted.Eagerly, emptySet())
    val blockedSeriesCategoryIds: StateFlow<Set<String>> =
        combine(seriesCategories, hiddenCategories, isParentalUnlocked) { cats, hidden, unlocked ->
            AdultFilter.blockedIds(cats.map { it.categoryId to it.categoryName }, hidden, unlocked)
        }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    // Türün kategorisiz olduğunun doğrulandığı oturum; oturum sayacından farklıysa doğrulama geçersizdir.
    private val liveCategoryLessAt = MutableStateFlow(NOT_CONFIRMED)
    private val vodCategoryLessAt = MutableStateFlow(NOT_CONFIRMED)
    private val seriesCategoryLessAt = MutableStateFlow(NOT_CONFIRMED)

    /**
     * İçerik süzgeçleri: engelli kategori kimlikleri; kategoriler henüz bilinmiyorsa null.
     * Liste yayınlayan akışlar bunlarla süzülür ve null iken boş liste verir (bkz. [contentFilterFlow]).
     * Yukarıdaki kümeler ise kategoriler yokken yalnız gizlenenleri içerir; tek tek kararlarda kullanılır.
     */
    val liveContentFilter: StateFlow<Set<String>?> = contentFilter(
        liveCategories.map { cats -> cats.map { it.categoryId to it.categoryName } }, liveCategoryLessAt
    )
    val vodContentFilter: StateFlow<Set<String>?> = contentFilter(
        vodCategories.map { cats -> cats.map { it.categoryId to it.categoryName } }, vodCategoryLessAt
    )
    val seriesContentFilter: StateFlow<Set<String>?> = contentFilter(
        seriesCategories.map { cats -> cats.map { it.categoryId to it.categoryName } }, seriesCategoryLessAt
    )

    private fun contentFilter(categories: Flow<List<Pair<String, String>>>, categoryLessAt: StateFlow<Int>): StateFlow<Set<String>?> =
        contentFilterFlow(categories, hiddenCategories, isParentalUnlocked, categoryLessAt, sessionEpoch)
            .stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * İçerik yazılmadan önce: süzgeç yeni +18 ([adult]) ve gizli ([hidden]) kategorileri tanıyana dek bekler.
     * Süzgeç kapalıysa (null) zaten hiçbir içerik gösterilmez.
     */
    suspend fun awaitFilter(filter: StateFlow<Set<String>?>, adult: Set<String>, hidden: Set<String>) {
        if (adult.isEmpty() && hidden.isEmpty()) return
        withTimeoutOrNull(FILTER_WAIT_MS) {
            combine(filter, isParentalUnlocked) { blocked, unlocked ->
                blocked == null || blocked.containsAll(if (unlocked) hidden else hidden + adult)
            }.first { it }
        }
    }

    /** [epoch] oturumunda bu türün hiç kategorisi olmadığı ama içeriği olduğu doğrulandı: süzgeç kategori beklemez. */
    fun markLiveCategoryLess(epoch: Int) {
        liveCategoryLessAt.value = epoch
    }

    fun markVodCategoryLess(epoch: Int) {
        vodCategoryLessAt.value = epoch
    }

    fun markSeriesCategoryLess(epoch: Int) {
        seriesCategoryLessAt.value = epoch
    }

    /** Listede +18 kategori var mı? (Kilit düğmesi yalnız o zaman gösterilir; kilit açıkken de var sayılır.) */
    val hasAdultLiveCategory: StateFlow<Boolean> = combine(liveCategories, isKidsProfile) { cats, kids -> !kids && cats.any { AdultFilter.isAdult(it.categoryName) } }
        .stateIn(scope, SharingStarted.Eagerly, false)
    val hasAdultVodCategory: StateFlow<Boolean> = combine(vodCategories, isKidsProfile) { cats, kids -> !kids && cats.any { AdultFilter.isAdult(it.categoryName) } }
        .stateIn(scope, SharingStarted.Eagerly, false)
    val hasAdultSeriesCategory: StateFlow<Boolean> = combine(seriesCategories, isKidsProfile) { cats, kids -> !kids && cats.any { AdultFilter.isAdult(it.categoryName) } }
        .stateIn(scope, SharingStarted.Eagerly, false)

    fun isAdultCategory(name: String): Boolean = AdultFilter.isAdult(name)

    val sortByName: StateFlow<Boolean> = preferences.sortCategoriesByNameFlow.stateIn(scope, SharingStarted.Eagerly, false)

    val categoryNames: StateFlow<Map<String, String>> =
        preferences.categoryNamesFlow.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Kendiliğinden gizlenmiş yeni kategoriler; yönetim ekranında işaretli durur. */
    val newCategories: StateFlow<Set<String>> = combine(
        preferences.newCategoriesFlow, liveCategories, vodCategories, seriesCategories, isParentalUnlocked
    ) { marked, live, movies, series, isUnlocked ->
        if (marked.isEmpty()) return@combine emptySet()
        // Kullanıcının göremeyeceği (+18 kilitli ya da listeden kalkmış) kategori sayılmaz
        val listed = live.map { it.categoryId to it.categoryName } + movies.map { it.categoryId to it.categoryName } +
            series.map { it.categoryId to it.categoryName }
        listed.filter { (id, name) -> id in marked && (isUnlocked || !AdultFilter.isAdult(name)) }.mapTo(HashSet()) { it.first }
    }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** Kullanıcı yeni kategorileri gördü: gizli kalırlar, "yeni geldi" işareti kalkar. */
    fun acknowledgeNewCategories(ids: Set<String>) {
        if (ids.isNotEmpty()) scope.launch { preferences.unmarkNewCategories(ids.toSet()) }
    }

    fun renameCategory(kind: CategoryKind, categoryId: String, name: String?) {
        scope.launch { preferences.setCategoryName(kind, categoryId, name) }
    }

    private val display: Flow<CategoryDisplay> =
        combine(hiddenCategories, pinnedCategories, isParentalUnlocked, sortByName, categoryNames, ::CategoryDisplay)

    val visibleLiveCategories: StateFlow<List<LiveCategory>> = combine(liveCategories, display) { cats, display ->
        display.arrange(cats, CategoryKind.LIVE, { it.categoryId }, { it.categoryName }) { cat, name -> cat.copy(categoryName = name) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val visibleVodCategories: StateFlow<List<VodCategory>> = combine(vodCategories, display) { cats, display ->
        display.arrange(cats, CategoryKind.MOVIE, { it.categoryId }, { it.categoryName }) { cat, name -> cat.copy(categoryName = name) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val visibleSeriesCategories: StateFlow<List<SeriesCategory>> = combine(seriesCategories, display) { cats, display ->
        display.arrange(cats, CategoryKind.SERIES, { it.categoryId }, { it.categoryName }) { cat, name -> cat.copy(categoryName = name) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun toggleCategoryHidden(categoryId: String, isHidden: Boolean) {
        scope.launch {
            preferences.setCategoryHidden(categoryId, isHidden)
        }
    }

    fun setAllCategoriesHidden(categoryIds: Collection<String>, isHidden: Boolean) {
        scope.launch {
            preferences.setAllCategoriesHidden(categoryIds, isHidden)
        }
    }

    fun toggleCategoryPinned(categoryId: String) {
        scope.launch {
            preferences.toggleCategoryPinned(categoryId)
        }
    }

    fun unlockParental(pin: String): Boolean {
        if (isKidsProfile.value) return false // G-075: çocuk profilinde kilit açılmaz
        if (ParentalPin.canUnlock(parentalPin.value, pin)) {
            parentalUnlockedRaw.value = true
            return true
        }
        return false
    }

    /** PIN henüz belirlenmemişken ilk PIN'i kaydeder ve kilidi açar. Geçersizse false döner. */
    fun createParentalPin(pin: String, repeat: String): Boolean {
        if (isKidsProfile.value) return false // G-075
        if (parentalPin.value.isNotEmpty() || ParentalPin.validateNewPin(pin, repeat) != null) return false
        setParentalPin(pin)
        parentalUnlockedRaw.value = true
        return true
    }

    fun lockParental() {
        parentalUnlockedRaw.value = false
    }

    fun setParentalPin(newPin: String) {
        scope.launch {
            preferences.setParentalPin(newPin)
        }
    }

    fun toggleCategoryHidden(categoryId: String) {
        scope.launch {
            preferences.toggleCategoryHidden(categoryId)
        }
    }
}
