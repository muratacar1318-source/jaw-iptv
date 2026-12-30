@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.tivimax.player.ui.catalog

import com.tivimax.player.ui.vm.ShelfTarget
import com.tivimax.player.ui.design.JawEmptyState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.SortOption
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.*
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.isWideLayout
import com.tivimax.player.ui.design.jawPanel
import com.tivimax.player.ui.main.ShelfSectionHeader
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class SeriesShelfData(
    val topRated: List<SeriesStream> = emptyList(),
    val categories: List<Pair<CategoryUiItem, List<SeriesStream>>> = emptyList(),
    val countsByCat: Map<String, Int> = emptyMap(),
    val isReady: Boolean = false
)

/** Son hesaplanan raflar. Ekrana dönünce liste aynıysa bekleme simgesi olmadan hemen çizilir. */
private var lastShelfData: Triple<List<SeriesStream>, List<CategoryUiItem>, SeriesShelfData>? = null

private val filterMemory = CatalogFilterMemory<SeriesStream>()

internal fun releaseSeriesShelfData() {
    lastShelfData = null
    filterMemory.last = null
}

/** Kategori raflarını arka planda hazırlar. */
@Composable
private fun rememberSeriesShelfData(seriesList: List<SeriesStream>, uiCategories: List<CategoryUiItem>): SeriesShelfData {
    val shelfData by produceState(
        initialValue = lastShelfData
            ?.takeIf { it.first === seriesList && it.second == uiCategories }
            ?.third ?: SeriesShelfData(),
        seriesList,
        uiCategories
    ) {
        val cached = lastShelfData
        if (cached != null && cached.first === seriesList && cached.second == uiCategories) {
            value = cached.third
            return@produceState
        }
        val computed = withContext(Dispatchers.Default) {
            val grouped = seriesList.groupBy { it.categoryId }
            SeriesShelfData(
                topRated = seriesList
                    .distinctBy { it.seriesId }
                    .sortedByDescending {
                        it.rating?.replace(',', '.')?.toFloatOrNull()
                            ?: (it.rating5Based?.toFloat()?.times(2f) ?: 0f)
                    }
                    .take(18),
                categories = uiCategories.mapNotNull { cat ->
                    val list = grouped[cat.id]?.distinctBy { it.seriesId }?.take(16)
                    if (!list.isNullOrEmpty()) cat to list else null
                },
                countsByCat = grouped.mapValues { it.value.size },
                isReady = true
            )
        }
        lastShelfData = Triple(seriesList, uiCategories, computed)
        value = computed
    }
    return shelfData
}

@Composable
fun JawMediaCatalogScreen(viewModel: MainViewModel) {
    val categories by viewModel.visibleSeriesCategories.collectAsState()
    val seriesList by viewModel.seriesStreams.collectAsState()
    val selectedCategory by viewModel.selectedSeriesCategory.collectAsState()
    val isLoading by viewModel.seriesLoading.collectAsState()
    val currentSort by viewModel.seriesSortOption.collectAsState()

    val isTvDevice = LocalIsTvDevice.current
    val isWideScreen = isWideLayout()
    val isMobilePortrait = !isTvDevice && !isWideScreen

    var showCategorySheet by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var mobileSortMenuOpen by remember { mutableStateOf(false) }

    val totalSeriesCount = remember(categories) {
        categories.firstOrNull { it.categoryId == "all" }?.itemCount
            ?: categories.filter { it.categoryId != "all" }.sumOf { it.itemCount }
    }
    val selectedCategoryItem = remember(categories, selectedCategory) {
        if (selectedCategory == "all" || selectedCategory.isEmpty()) null
        else categories.firstOrNull { it.categoryId == selectedCategory }
    }
    val selectedCategoryName = if (selectedCategory == "all" || selectedCategory.isEmpty()) {
        "Tüm diziler"
    } else {
        CatalogGroups.nameOf(selectedCategory) ?: selectedCategoryItem?.categoryName ?: "Tüm diziler"
    }

    val uiCategories = remember(categories) {
        categories
            .filter { it.categoryId != "all" }
            .distinctBy { it.categoryId }
            .map {
                CategoryUiItem(
                    id = it.categoryId,
                    name = it.categoryName,
                    count = it.itemCount,
                    icon = Icons.Default.Folder,
                    iconTint = JawColors.Accent
                )
            }
    }

    val searchQuery by viewModel.seriesSearchQuery.collectAsState()
    val hasActiveCategory = selectedCategory != "all" && selectedCategory.isNotEmpty()
    val hasSearch = searchQuery.isNotBlank()
    val isCatalogGroup = CatalogGroups.isGroup(selectedCategory)
    // Kilit kapanınca ya da kategori gizlenince seçim boş ekranda kalmasın
    val isSelectionGone = hasActiveCategory && !isCatalogGroup && categories.isNotEmpty() && selectedCategoryItem == null
    LaunchedEffect(isSelectionGone) {
        if (isSelectionGone) viewModel.loadSeriesStreams("all")
    }

    // Kategoriden raflara dönerken bütün liste okunana dek eski kategorinin listesi durur; raflar onunla çizilmez
    val listKey by viewModel.seriesStreamsKey.collectAsState()
    val isListReady = listKey?.first == selectedCategory && listKey?.second.isNullOrBlank()

    val filter by viewModel.catalogFilters.series.collectAsState()
    val seenForFilter by viewModel.recommendations.startedSeriesIds.collectAsState()
    val seenIds: Set<Int> = if (filter.hideSeen) seenForFilter else emptySet()
    val filtered = rememberFilteredCatalog(seriesList, filter, seenIds, filterMemory) { CatalogReader.series() }
    // Izgarada arama da olabilir: liste hem kategoriye hem aramaya ait olmalı
    val isGridListReady = listKey?.first == selectedCategory && listKey?.second == searchQuery && filtered.isReady
    // Liste daha okunmadıysa "dizi yok" yerine yükleniyor görünür
    val isGridLoading = isLoading || (listKey == null && seriesList.isEmpty()) || (!filtered.isReady && filtered.items.isEmpty())
    val isLoadFailed by viewModel.seriesLoadFailed.collectAsState()
    val activePlaylist by viewModel.activePlaylist.collectAsState()
    // M3U listede dizi hiç gelmez; orada indirme önerilmez
    val unfinishedSetup: (@Composable () -> Unit)? =
        if (isSetupUnfinished(activePlaylist) && activePlaylist?.isM3u != true) {
            { UnfinishedSetupState(viewModel, "Diziler") }
        } else null

    val prefersShelfMode by viewModel.seriesUseShelfMode.collectAsState()
    val tvCatalogLayout by viewModel.tvCatalogLayout.collectAsState()
    // TV'de tek düzen vardır ve yalnız Ayarlar'dan değişir; ekrandaki düzen düğmeleri telefon ve tablete aittir
    val useShelfMode = if (isTvDevice) tvCatalogLayout == UserPreferences.TV_CATALOG_SHELVES else prefersShelfMode
    val favoriteSeriesIds by viewModel.favoriteSeriesIds.collectAsState()
    // Kategorilerin üstünde duran hazır gruplar: son izlenenler, favoriler, son eklenenler
    val groupRows = remember(favoriteSeriesIds.size) { CatalogGroups.rows(favoriteSeriesIds.size) }
    val recentSeries by viewModel.recentSeries.collectAsState()
    val hasAdultSeries by viewModel.hasAdultSeriesCategory.collectAsState()
    var shelfSortMenuOpen by remember { mutableStateOf(false) }
    var showShelfCategoryPicker by remember { mutableStateOf(false) }

    var showFilter by remember { mutableStateOf(false) }
    val filterFocus = remember { FocusRequester() }
    var isFilterFocusWanted by remember { mutableStateOf(false) }
    val applyFilter: (CatalogFilter) -> Unit = { next ->
        if (next != filter) {
            viewModel.catalogFilters.series.value = next
            // Süzgeç açılıp kapanınca düzen değişebilir ve odaktaki öğe kaybolur; düğme her düzende vardır.
            // Raflara dönülürken açılmış raf varsa odak oraya gider.
            isFilterFocusWanted = isTvDevice && (next.isActive || !useShelfMode || hasActiveCategory || hasSearch ||
                viewModel.catalogPositions.openedShelf("series") == null)
        }
    }
    val returnToShelves: () -> Unit = {
        if (filter.isActive) {
            viewModel.catalogFilters.series.value = CatalogFilter()
            isFilterFocusWanted = isTvDevice && viewModel.catalogPositions.openedShelf("series") == null
        }
    }
    LaunchedEffect(isFilterFocusWanted) {
        if (!isFilterFocusWanted) return@LaunchedEffect
        for (attempt in 0 until 10) {
            withFrameNanos { }
            delay(40)
            if (filterFocus.requestFocusSafely()) break
        }
        isFilterFocusWanted = false
    }
    val filterControl = CatalogFilterControl(
        filter = filter,
        onOpen = { showFilter = true },
        onClear = { applyFilter(CatalogFilter()) },
        buttonFocus = filterFocus,
        hasSource = seriesList.isNotEmpty()
    )
    if (showFilter) {
        CatalogFilterDialog(
            source = seriesList,
            filter = filter,
            seenIds = seenForFilter,
            isSeries = true,
            newReader = { CatalogReader.series() },
            onApply = {
                showFilter = false
                applyFilter(it)
            },
            onDismiss = { showFilter = false }
        )
    }
    // Raflar süzülmez: süzgeç açıkken ızgara gösterilir, Geri önce süzgeci kapatıp raflara döner
    val isFilteringShelves = useShelfMode && filter.isActive

    // TV'de arama veya "Tümünü gör" ile açılan kategoriden Geri tuşuyla doğrudan raflara dön
    BackHandler(
        enabled = (isTvDevice && (hasSearch || (useShelfMode && hasActiveCategory))) || isFilteringShelves ||
            (!isTvDevice && (showCategorySheet || hasSearch || hasActiveCategory))
    ) {
        when {
            showCategorySheet -> showCategorySheet = false
            hasSearch -> viewModel.setSeriesSearchQuery("")
            hasActiveCategory -> {
                // Süzgeç sürerken raflar yerine bütün listenin ızgarası gelir; odaktaki afiş onda olmayabilir
                if (isTvDevice && isFilteringShelves) isFilterFocusWanted = true
                viewModel.loadSeriesStreams("all")
            }
            isFilteringShelves -> returnToShelves()
        }
    }

    // Kategori seçmek aramayı bitirir; arama dolu kalırsa liste arama sonucunda takılırdı
    val selectCategory: (String) -> Unit = { id ->
        viewModel.setSeriesSearchQuery("")
        viewModel.loadSeriesStreams(id)
    }

    if (showCategorySheet) {
        MediaCategoryBottomSheet(
            title = "Dizi kategorileri",
            groups = groupRows,
            categories = uiCategories,
            selectedCategoryId = selectedCategory,
            totalCount = totalSeriesCount,
            onCategorySelected = selectCategory,
            onDismissRequest = { showCategorySheet = false }
        )
    }

    if (showCategoryDialog) {
        CategoryManagementDialog(
            viewModel = viewModel,
            initialTab = 2,
            onDismiss = { showCategoryDialog = false }
        )
    }

    if (showShelfCategoryPicker) {
        SeriesCategoryPickerDialog(
            title = "Dizi kategorileri",
            allLabel = "Tüm diziler",
            totalCount = totalSeriesCount,
            groups = groupRows,
            categories = uiCategories,
            selectedCategoryId = selectedCategory,
            onSelect = { catId ->
                showShelfCategoryPicker = false
                selectCategory(catId)
            },
            onDismiss = { showShelfCategoryPicker = false }
        )
    }

    if (isMobilePortrait) {
        // MOBİL DİZİLER DENEYİMİ: Kompakt tek satır üst araç çubuğu + 3 sütunlu kenardan kenara ızgara veya temiz editoryal raflar
        val showMobileShelf = useShelfMode && !hasActiveCategory && !hasSearch && !filter.isActive

        Column(modifier = Modifier.fillMaxSize()) {
            val categoryPill: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .height(JawSizes.MinTouch)
                        .dpadFocusable(
                            shape = JawShapes.Pill,
                            focusedBorderColor = JawColors.FocusBorder,
                            onClick = { showCategorySheet = true }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = JawShapes.Pill,
                        color = if (hasActiveCategory) JawColors.Accent.copy(alpha = 0.16f) else JawColors.SurfaceVariant.copy(alpha = 0.85f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (!hasActiveCategory) {
                                Text(
                                    text = "Kategoriler",
                                    color = JawColors.TextPrimary,
                                    fontSize = JawText.Secondary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = if (hasActiveCategory) "Kategoriler" else null,
                                tint = if (hasActiveCategory) JawColors.Accent else JawColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (hasActiveCategory) 4.dp else JawSizes.ScreenEdge, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasActiveCategory) {
                        Box(
                            modifier = Modifier
                                .size(JawSizes.IconButton)
                                .clip(CircleShape)
                                .dpadFocusable(
                                    shape = CircleShape,
                                    focusedBorderColor = JawColors.FocusBorder,
                                    onClick = { selectCategory("all") }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Tüm diziler",
                                tint = JawColors.TextPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    // Bölüm adı üst çubukta yazıyor: kategori seçili değilken yerini "Kategoriler" düğmesi alır
                    if (hasActiveCategory) {
                        Text(
                            text = selectedCategoryName,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.SectionTitle,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        categoryPill()
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Kategori seçiliyken yer kategori adına kalır
                    if (!hasActiveCategory) ParentalLockChip(viewModel, hasAdultSeries)

                    if (hasActiveCategory) categoryPill()

                    if (!isCatalogGroup || hasSearch) Box {
                        Box(
                            modifier = Modifier
                                .size(JawSizes.IconButton)
                                .clip(CircleShape)
                                .dpadFocusable(
                                    shape = CircleShape,
                                    focusedBorderColor = JawColors.FocusBorder,
                                    onClick = { mobileSortMenuOpen = true }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sırala",
                                tint = if (currentSort != SortOption.DEFAULT) JawColors.Accent else JawColors.TextSecondary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        SeriesSortDropdownMenu(
                            expanded = mobileSortMenuOpen,
                            currentSort = currentSort,
                            onSelect = {
                                viewModel.setSeriesSort(it)
                                mobileSortMenuOpen = false
                            },
                            onDismiss = { mobileSortMenuOpen = false }
                        )
                    }

                    CatalogFilterIconButton(filterControl)

                    Box(
                        modifier = Modifier
                            .size(JawSizes.IconButton)
                            .clip(CircleShape)
                            .dpadFocusable(
                                shape = CircleShape,
                                focusedBorderColor = JawColors.FocusBorder,
                                onClick = {
                                    if (showMobileShelf) {
                                        viewModel.setSeriesUseShelfMode(false)
                                    } else {
                                        viewModel.setSeriesUseShelfMode(true)
                                        returnToShelves()
                                        if (hasActiveCategory || hasSearch) selectCategory("all")
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (showMobileShelf) Icons.Default.GridView else Icons.Default.ViewCarousel,
                            contentDescription = if (showMobileShelf) "Izgara görünümü" else "Raf görünümü",
                            tint = JawColors.TextSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            if (showMobileShelf && !isLoading && (seriesList.isNotEmpty() || !isListReady)) {
                // MOBİL RAF GÖRÜNÜMÜ (Kutusuz editoryal kategori şeritleri)
                val shelfData = if (isListReady) rememberSeriesShelfData(seriesList, uiCategories) else SeriesShelfData()

                if (!shelfData.isReady) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
                    }
                } else {
                    LazyColumn(
                        state = rememberShelfListState(viewModel.catalogPositions, "series:raf"),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        fun categoryShelves(shelves: List<Pair<CategoryUiItem, List<SeriesStream>>>) {
                            itemsIndexed(shelves, key = { idx, pair -> "mob_ser_shelf_${pair.first.id}_$idx" }) { _, (cat, catSeries) ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MobileSeriesShelfHeader(
                                        title = cat.name,
                                        onSeeAllClick = { viewModel.loadSeriesStreams(cat.id) }
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(horizontal = JawSizes.ScreenEdge),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        itemsIndexed(catSeries, key = { idx, it -> "mob_shelf_${cat.id}_${it.seriesId}_$idx" }) { _, series ->
                                            Box(modifier = Modifier.width(116.dp)) {
                                                MediaPosterCard(
                                                    imageUrl = series.cover,
                                                    title = series.name,
                                                    subtitle = "",
                                                    rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                                    isFavorite = favoriteSeriesIds.contains(series.seriesId.toString()),
                                                    onFocusChange = { if (it) viewModel.prefetchSeriesDetail(series) },
                                                    onClick = { viewModel.loadSeriesDetail(series) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (recentSeries.isNotEmpty()) categoryShelves(listOf(groupRows.first() to recentSeries))

                        if (shelfData.topRated.isNotEmpty()) {
                            item(key = "mob_series_shelf_top") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Öne çıkanlar",
                                        color = JawColors.TextPrimary,
                                        fontSize = JawText.SectionTitle,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = JawSizes.ScreenEdge)
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(horizontal = JawSizes.ScreenEdge),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        itemsIndexed(shelfData.topRated, key = { idx, it -> "mob_top_ser_${it.seriesId}_$idx" }) { _, series ->
                                            Box(modifier = Modifier.width(124.dp)) {
                                                MediaPosterCard(
                                                    imageUrl = series.cover,
                                                    title = series.name,
                                                    subtitle = "",
                                                    rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                                    isFavorite = favoriteSeriesIds.contains(series.seriesId.toString()),
                                                    onFocusChange = { if (it) viewModel.prefetchSeriesDetail(series) },
                                                    onClick = { viewModel.loadSeriesDetail(series) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        categoryShelves(shelfData.categories)

                    }
                }
            } else {
                // MOBİL 3 SÜTUNLU KENARDAN KENARA AFİŞ IZGARASI
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    JawMediaContentGrid(
                        isLoading = isGridLoading,
                        isListReady = isGridListReady,
                        isLoadFailed = isLoadFailed,
                        unfinishedSetup = unfinishedSetup,
                        onRetry = { viewModel.loadSeriesStreams(selectedCategory) },
                        seriesList = filtered.items,
                        filterControl = filterControl,
                        favoriteSeriesIds = favoriteSeriesIds,
                        searchQuery = searchQuery,
                        onClearSearch = { viewModel.setSeriesSearchQuery("") },
                        onSearchAllLive = { viewModel.searchAcrossAllLive(searchQuery) },
                        onSearchAllVod = { viewModel.searchAcrossAllVod(searchQuery) },
                        onSearchAllSeries = { viewModel.searchAcrossAllSeries(searchQuery) },
                        currentSort = currentSort,
                        onSortSelected = { sort -> viewModel.setSeriesSort(sort) },
                        onSeriesClick = { series -> viewModel.loadSeriesDetail(series) },
                        onSeriesFocus = { series -> viewModel.prefetchSeriesDetail(series) },
                        isWideScreen = false,
                        isMobileCompact = true,
                        selectedCategory = selectedCategory,
                        positionStore = viewModel.catalogPositions
                    )
                }
            }
        }
    } else if (isTvDevice && !useShelfMode) {
        TvCatalogLayout(
            title = if (hasSearch) "Arama sonuçları" else selectedCategoryName,
            countText = if (isGridListReady && !isLoading) "${filtered.items.size} dizi" else "",
            allLabel = "Tüm diziler",
            totalCount = totalSeriesCount,
            groups = groupRows,
            categories = uiCategories,
            selectedCategoryId = selectedCategory,
            isContentReady = isGridListReady && !isLoading,
            isSearching = hasSearch,
            onCategorySelected = selectCategory,
            onManageCategories = { showCategoryDialog = true },
            categoryFooter = { ParentalLockRow(viewModel, hasAdultSeries) },
            actions = {
                SeriesTonalPill(label = "Ara", icon = Icons.Default.Search, onClick = { viewModel.navigateTo(Screen.Search) })
                SeriesTonalPill(
                    label = filterControl.label,
                    icon = Icons.Default.FilterAlt,
                    isActive = filter.isActive,
                    modifier = Modifier.focusRequester(filterFocus),
                    onClick = filterControl.onOpen
                )
                // Hazır grupların kendi sırası vardır; sıralama onları değiştirmez
                if (!isCatalogGroup || hasSearch) SeriesTonalPill(
                    label = when (currentSort) {
                        SortOption.ADDED_DESC -> "Eklenme"
                        SortOption.RATING_DESC -> "Puan"
                        SortOption.NAME_ASC -> "A - Z"
                        SortOption.NAME_DESC -> "Z - A"
                        SortOption.DEFAULT -> "Sırala"
                    },
                    icon = Icons.AutoMirrored.Filled.Sort,
                    isActive = currentSort != SortOption.DEFAULT,
                    onClick = { shelfSortMenuOpen = true }
                )
                SeriesSortDropdownMenu(
                    expanded = shelfSortMenuOpen,
                    currentSort = currentSort,
                    onSelect = {
                        viewModel.setSeriesSort(it)
                        shelfSortMenuOpen = false
                    },
                    onDismiss = { shelfSortMenuOpen = false }
                )
            }
        ) {
            JawMediaContentGrid(
                isLoading = isGridLoading,
                isListReady = isGridListReady,
                isLoadFailed = isLoadFailed,
                unfinishedSetup = unfinishedSetup,
                onRetry = { viewModel.loadSeriesStreams(selectedCategory) },
                seriesList = filtered.items,
                filterControl = filterControl,
                favoriteSeriesIds = favoriteSeriesIds,
                searchQuery = searchQuery,
                onClearSearch = { viewModel.setSeriesSearchQuery("") },
                onSearchAllLive = { viewModel.searchAcrossAllLive(searchQuery) },
                onSearchAllVod = { viewModel.searchAcrossAllVod(searchQuery) },
                onSearchAllSeries = { viewModel.searchAcrossAllSeries(searchQuery) },
                currentSort = currentSort,
                onSortSelected = { sort -> viewModel.setSeriesSort(sort) },
                onSeriesClick = { series -> viewModel.loadSeriesDetail(series) },
                onSeriesFocus = { series -> viewModel.prefetchSeriesDetail(series) },
                isWideScreen = true,
                isMobileCompact = false,
                selectedCategory = selectedCategory,
                positionStore = viewModel.catalogPositions,
                isTvPane = true
            )
        }
    } else if (useShelfMode && !hasActiveCategory && !hasSearch && !filter.isActive && !isLoading && (seriesList.isNotEmpty() || !isListReady)) {
        // TV & GENİŞ EKRAN SİNEMA DİZİ RAFLARI GÖRÜNÜMÜ (Default dispatcher'da gruplama)
        val shelfData = if (isListReady) rememberSeriesShelfData(seriesList, uiCategories) else SeriesShelfData()
        val topSeries = shelfData.topRated
        val shelfPosterWidth = if (isTvDevice) 132.dp else 148.dp
        val topPosterWidth = if (isTvDevice) 132.dp else 152.dp

        // TV: üst kontrol şeridi (Ara, Sırala…) listenin dışında, hep görünür; Menü tuşu kategori düzenlemeyi açar.
        val shelfControls: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Diziler",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.ScreenTitle,
                        fontWeight = FontWeight.Bold
                    )
                    if (totalSeriesCount > 0) {
                        Text(
                            text = "$totalSeriesCount dizi",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }

                Row(
                    // Dar tablette düğmeler sığmazsa ezilmek yerine yana kayar
                    modifier = if (isTvDevice) Modifier else Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isTvDevice) SeriesTonalPill(
                        label = "Kategoriler",
                        icon = Icons.Default.Folder,
                        onClick = { showShelfCategoryPicker = true }
                    )

                    ParentalLockChip(viewModel, hasAdultSeries)

                    SeriesTonalPill(
                        label = "Ara",
                        icon = Icons.Default.Search,
                        onClick = { viewModel.navigateTo(Screen.Search) }
                    )

                    SeriesTonalPill(
                        label = filterControl.label,
                        icon = Icons.Default.FilterAlt,
                        isActive = filter.isActive,
                        modifier = Modifier.focusRequester(filterFocus),
                        onClick = filterControl.onOpen
                    )

                    Box {
                        val sortLabel = when (currentSort) {
                            SortOption.ADDED_DESC -> "Eklenme"
                            SortOption.RATING_DESC -> "Puan"
                            SortOption.NAME_ASC -> "A - Z"
                            SortOption.NAME_DESC -> "Z - A"
                            SortOption.DEFAULT -> "Sırala"
                        }
                        SeriesTonalPill(
                            label = sortLabel,
                            icon = Icons.AutoMirrored.Filled.Sort,
                            isActive = currentSort != SortOption.DEFAULT,
                            onClick = { shelfSortMenuOpen = true }
                        )
                        SeriesSortDropdownMenu(
                            expanded = shelfSortMenuOpen,
                            currentSort = currentSort,
                            onSelect = {
                                viewModel.setSeriesSort(it)
                                shelfSortMenuOpen = false
                            },
                            onDismiss = { shelfSortMenuOpen = false }
                        )
                    }


                    if (!isTvDevice) SeriesTonalPill(
                        label = "Klasik liste",
                        icon = Icons.AutoMirrored.Filled.MenuOpen,
                        onClick = { viewModel.setSeriesUseShelfMode(false) }
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { ev ->
                    if (isTvDevice && ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN &&
                        ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_MENU
                    ) {
                        showCategoryDialog = true
                        true
                    } else false
                }
        ) {
        if (isTvDevice) {
            Box(modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 4.dp)) {
                shelfControls()
            }
        }
        // Kayıtlı konum kısa "yükleniyor" listesinde sıfırlanmasın diye liste ancak raflar hazır olunca kurulur
        if (!shelfData.isReady) {
            if (!isTvDevice) {
                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) { shelfControls() }
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
            }
        } else {
        val shelfListState = rememberShelfListState(viewModel.catalogPositions, "series:raf")
        val shelfIds = remember(shelfData, recentSeries.isNotEmpty()) {
            listOfNotNull(
                CatalogGroups.RECENTS.takeIf { recentSeries.isNotEmpty() },
                ShelfTarget.TOP_SHELF.takeIf { topSeries.isNotEmpty() }
            ) + shelfData.categories.map { it.first.id }
        }
        val shelfFocus = rememberShelfFocusRestore("series", viewModel.catalogPositions, isTvDevice, shelfListState, shelfIds)
        TvPinnedShelfScroll(enabled = isTvDevice) {
        LazyColumn(
            state = shelfListState,
            modifier = Modifier
                .fillMaxSize(),
            contentPadding = PaddingValues(top = 10.dp, bottom = if (isTvDevice) 320.dp else 40.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTvDevice) 18.dp else 22.dp)
        ) {
            if (!isTvDevice) {
                item(key = "series_shelf_controls") {
                    Box(modifier = Modifier.padding(horizontal = JawSizes.ScreenEdge)) { shelfControls() }
                }
            }

            fun categoryShelves(shelves: List<Pair<CategoryUiItem, List<SeriesStream>>>) {
                itemsIndexed(shelves, key = { idx, pair -> "ser_shelf_${pair.first.id}_$idx" }) { _, (cat, catSeries) ->
                    val catTotalCount = cat.count.takeIf { it > 0 } ?: shelfData.countsByCat[cat.id]
                    if (isTvDevice) {
                        TvPosterShelf(
                            title = cat.name,
                            count = catTotalCount,
                            items = catSeries.take(TV_SHELF_MAX_ITEMS),
                            itemKey = { _, it -> "shelf_${cat.id}_${it.seriesId}" },
                            posterWidth = shelfPosterWidth,
                            onSeeAllClick = {
                                shelfFocus.remember(cat.id, null)
                                viewModel.loadSeriesStreams(cat.id)
                            },
                            restoreIndex = shelfFocus.target?.indexIn(cat.id, catSeries.map { it.seriesId }),
                            onFocusRestored = shelfFocus::done
                        ) { series ->
                            SeriesShelfPoster(series, favoriteSeriesIds, viewModel) {
                                shelfFocus.remember(cat.id, series.seriesId)
                            }
                        }
                    } else
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ShelfSectionHeader(
                            title = cat.name,
                            count = catTotalCount,
                            onSeeAllClick = { viewModel.loadSeriesStreams(cat.id) }
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(horizontal = JawSizes.ScreenEdge, vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().focusRestorer()
                        ) {
                            itemsIndexed(catSeries, key = { idx, it -> "shelf_${cat.id}_${it.seriesId}_$idx" }) { _, series ->
                                Box(modifier = Modifier.width(shelfPosterWidth)) {
                                    MediaPosterCard(
                                        imageUrl = series.cover,
                                        title = series.name,
                                        subtitle = "",
                                        rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                        isFavorite = favoriteSeriesIds.contains(series.seriesId.toString()),
                                        onFocusChange = { if (it) viewModel.prefetchSeriesDetail(series) },
                                        onClick = { viewModel.loadSeriesDetail(series) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (recentSeries.isNotEmpty()) categoryShelves(listOf(groupRows.first() to recentSeries))

            if (topSeries.isNotEmpty() && isTvDevice) {
                item(key = "series_shelf_top") {
                    TvPosterShelf(
                        title = "Öne çıkanlar",
                        count = null,
                        items = topSeries.take(TV_SHELF_MAX_ITEMS),
                        itemKey = { _, it -> "top_ser_${it.seriesId}" },
                        posterWidth = topPosterWidth,
                        onSeeAllClick = null,
                        restoreIndex = shelfFocus.target?.indexIn(ShelfTarget.TOP_SHELF, topSeries.map { it.seriesId }),
                        onFocusRestored = shelfFocus::done
                    ) { series ->
                        SeriesShelfPoster(series, favoriteSeriesIds, viewModel) {
                            shelfFocus.remember(ShelfTarget.TOP_SHELF, series.seriesId)
                        }
                    }
                }
            } else if (topSeries.isNotEmpty()) {
                item(key = "series_shelf_top") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(horizontal = JawSizes.ScreenEdge, vertical = 4.dp),
                        modifier = Modifier.fillMaxWidth().focusRestorer()
                    ) {
                        itemsIndexed(topSeries, key = { idx, it -> "top_ser_${it.seriesId}_$idx" }) { _, series ->
                            Box(modifier = Modifier.width(topPosterWidth)) {
                                MediaPosterCard(
                                    imageUrl = series.cover,
                                    title = series.name,
                                    subtitle = "",
                                    rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                    isFavorite = favoriteSeriesIds.contains(series.seriesId.toString()),
                                    onFocusChange = { if (it) viewModel.prefetchSeriesDetail(series) },
                                    onClick = { viewModel.loadSeriesDetail(series) }
                                )
                            }
                        }
                    }
                }
            }

            categoryShelves(shelfData.categories)

        }
        }
        }
        }
    } else {
        // TV / TABLET KLASİK LİSTE VEYA SEÇİLİ KATEGORİ IZGARASI
        val backToShelvesFocusRequester = remember { FocusRequester() }
        LaunchedEffect(selectedCategory, useShelfMode, hasSearch) {
            if (isTvDevice && isWideScreen && (hasActiveCategory || hasSearch) && useShelfMode && viewModel.catalogPositions.lastOpenedItemKey == null) {
                repeat(3) {
                    withFrameNanos { }
                    delay(70)
                    if (backToShelvesFocusRequester.requestFocusSafely()) return@LaunchedEffect
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!useShelfMode) {
                CategorySidebar(
                    groups = groupRows,
                    categories = uiCategories,
                    selectedCategoryId = selectedCategory,
                    onCategorySelected = selectCategory,
                    title = "Kategoriler",
                    totalCount = totalSeriesCount,
                    allLabel = "Tüm diziler",
                    tvFocusBehavior = isTvDevice,
                    footer = if (isTvDevice) {
                        {
                            ParentalLockRow(viewModel, hasAdultSeries)
                        }
                    } else null
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = JawShapes.Pill,
                            color = JawColors.Accent.copy(alpha = 0.16f),
                            modifier = Modifier
                                .focusRequester(backToShelvesFocusRequester)
                                .dpadFocusable(
                                    shape = JawShapes.Pill,
                                    focusedBorderColor = JawColors.FocusBorder,
                                    onClick = {
                                        returnToShelves()
                                        viewModel.setSeriesUseShelfMode(true)
                                        if (hasSearch) viewModel.setSeriesSearchQuery("")
                                        if (hasActiveCategory) viewModel.loadSeriesStreams("all")
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = JawColors.Accent, modifier = Modifier.size(15.dp))
                                Text("Raflara dön", color = JawColors.Accent, fontSize = JawText.Secondary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Text(
                            text = if (hasSearch) "Arama sonuçları" else selectedCategoryName,
                            color = JawColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (useShelfMode && !isTvDevice) {
                        SeriesTonalPill(
                            label = "Kategoriler",
                            icon = Icons.AutoMirrored.Filled.MenuOpen,
                            muted = true,
                            onClick = { viewModel.setSeriesUseShelfMode(false) }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    JawMediaContentGrid(
                        isLoading = isGridLoading,
                        isListReady = isGridListReady,
                        isLoadFailed = isLoadFailed,
                        unfinishedSetup = unfinishedSetup,
                        onRetry = { viewModel.loadSeriesStreams(selectedCategory) },
                        seriesList = filtered.items,
                        filterControl = filterControl,
                        favoriteSeriesIds = favoriteSeriesIds,
                        searchQuery = searchQuery,
                        onClearSearch = { viewModel.setSeriesSearchQuery("") },
                        onSearchAllLive = { viewModel.searchAcrossAllLive(searchQuery) },
                        onSearchAllVod = { viewModel.searchAcrossAllVod(searchQuery) },
                        onSearchAllSeries = { viewModel.searchAcrossAllSeries(searchQuery) },
                        currentSort = currentSort,
                        onSortSelected = { sort -> viewModel.setSeriesSort(sort) },
                        onSeriesClick = { series -> viewModel.loadSeriesDetail(series) },
                        onSeriesFocus = { series -> viewModel.prefetchSeriesDetail(series) },
                        isWideScreen = true,
                        isMobileCompact = false,
                        selectedCategory = selectedCategory,
                        positionStore = viewModel.catalogPositions,
                        lockChip = {
                            if (!isTvDevice) {
                                ParentalLockChip(viewModel, hasAdultSeries)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesShelfPoster(
    series: SeriesStream,
    favoriteSeriesIds: Set<String>,
    viewModel: MainViewModel,
    onOpen: () -> Unit
) {
    MediaPosterCard(
        imageUrl = series.cover,
        title = series.name,
        subtitle = "",
        rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
        isFavorite = favoriteSeriesIds.contains(series.seriesId.toString()),
        onFocusChange = { if (it) viewModel.prefetchSeriesDetail(series) },
        onClick = {
            onOpen()
            viewModel.loadSeriesDetail(series)
        }
    )
}

@Composable
private fun MobileSeriesShelfHeader(
    title: String,
    onSeeAllClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = JawSizes.ScreenEdge, end = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = JawColors.TextPrimary,
            fontSize = JawText.SectionTitle,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = JawSizes.MinTouch)
                .clip(JawShapes.Small)
                .dpadFocusable(
                    shape = JawShapes.Small,
                    focusedBorderColor = JawColors.FocusBorder,
                    onClick = onSeeAllClick
                )
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Tümü",
                    color = JawColors.Accent,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = JawColors.Accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SeriesTonalPill(
    label: String,
    icon: ImageVector,
    isActive: Boolean = false,
    muted: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = JawShapes.Pill,
        color = if (isActive) JawColors.Accent.copy(alpha = 0.16f) else JawColors.SurfaceVariant.copy(alpha = 0.72f),
        modifier = modifier.dpadFocusable(
            shape = JawShapes.Pill,
            focusedBorderColor = JawColors.FocusBorder,
            onClick = onClick
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (muted) JawColors.TextSecondary else JawColors.Accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                color = when {
                    isActive -> JawColors.Accent
                    muted -> JawColors.TextSecondary
                    else -> JawColors.TextPrimary
                },
                fontSize = JawText.Secondary,
                fontWeight = if (muted) FontWeight.Medium else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false
            )
        }
    }
}

@Composable
private fun SeriesSortDropdownMenu(
    expanded: Boolean,
    currentSort: SortOption,
    onSelect: (SortOption) -> Unit,
    onDismiss: () -> Unit
) {
    if (!expanded) return
    val isTv = LocalIsTvDevice.current
    val options = remember {
        listOf(
            Triple(SortOption.ADDED_DESC, "Eklenme tarihi (yeni)", Icons.Default.Schedule),
            Triple(SortOption.RATING_DESC, "Puan sıralaması (en yüksek)", Icons.Default.Star),
            Triple(SortOption.NAME_ASC, "A - Z (isme göre)", Icons.Default.SortByAlpha),
            Triple(SortOption.NAME_DESC, "Z - A (isme göre ters)", Icons.Default.SortByAlpha),
            Triple(SortOption.DEFAULT, "Varsayılan sıra", Icons.Default.Reorder)
        )
    }

    if (isTv) {
        val initialFocusRequester = remember { FocusRequester() }
        val selectedIndex = remember(currentSort) {
            options.indexOfFirst { it.first == currentSort }.coerceAtLeast(0)
        }
        Dialog(onDismissRequest = onDismiss) {
            LaunchedEffect(Unit) {
                repeat(2) {
                    withFrameNanos { }
                    delay(60)
                    if (initialFocusRequester.requestFocusSafely()) return@LaunchedEffect
                }
            }
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .jawPanel(JawShapes.Large)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Sıralama",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )
                options.forEachIndexed { idx, (opt, label, icon) ->
                    val isSelected = currentSort == opt
                    var isFocused by remember { mutableStateOf(false) }
                    Surface(
                        shape = JawShapes.Medium,
                        color = when {
                            isFocused -> JawColors.SurfaceVariant
                            isSelected -> JawColors.Accent.copy(alpha = 0.16f)
                            else -> JawColors.SurfaceElevated.copy(alpha = 0.6f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (idx == selectedIndex) Modifier.focusRequester(initialFocusRequester) else Modifier)
                            .dpadFocusable(
                                shape = JawShapes.Medium,
                                focusedBorderColor = JawColors.FocusBorder,
                                onClick = { onSelect(opt) },
                                onFocusStateChange = { isFocused = it }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = when {
                                    opt == SortOption.RATING_DESC -> JawColors.Gold
                                    isSelected -> JawColors.Accent
                                    else -> JawColors.TextSecondary
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = label,
                                color = if (isSelected) JawColors.Accent else JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = JawColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier.background(JawColors.Surface)
        ) {
            options.forEach { (opt, label, icon) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            color = if (currentSort == opt) JawColors.Accent else JawColors.TextPrimary,
                            fontSize = 13.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = when {
                                opt == SortOption.RATING_DESC -> JawColors.Gold
                                opt == SortOption.ADDED_DESC -> JawColors.Accent
                                else -> JawColors.TextSecondary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    onClick = { onSelect(opt) }
                )
            }
        }
    }
}

@Composable
private fun SeriesCategoryPickerDialog(
    title: String,
    allLabel: String,
    totalCount: Int,
    groups: List<CategoryUiItem>,
    categories: List<CategoryUiItem>,
    selectedCategoryId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val initialFocusRequester = remember { FocusRequester() }
    val allItems = remember(groups, categories, allLabel, totalCount) {
        buildList {
            addAll(groups)
            add(CategoryUiItem(id = "all", name = allLabel, count = totalCount, icon = Icons.Default.GridView, iconTint = JawColors.Accent))
            addAll(categories.distinctBy { it.id })
        }
    }
    val selectedIndex = remember(allItems, selectedCategoryId) {
        val targetId = selectedCategoryId.ifEmpty { "all" }
        allItems.indexOfFirst { it.id == targetId }.coerceAtLeast(0)
    }

    Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(Unit) {
            repeat(2) {
                withFrameNanos { }
                delay(60)
                if (initialFocusRequester.requestFocusSafely()) return@LaunchedEffect
            }
        }
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .jawPanel(JawShapes.Large)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${categories.size} kategori",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(allItems, key = { idx, item -> "ser_pick_${item.id}_$idx" }) { idx, cat ->
                    val isSelected = (cat.id == "all" && (selectedCategoryId == "all" || selectedCategoryId.isEmpty())) ||
                        cat.id == selectedCategoryId
                    var isFocused by remember { mutableStateOf(false) }
                    Surface(
                        shape = JawShapes.Medium,
                        color = when {
                            isFocused -> JawColors.SurfaceVariant
                            isSelected -> JawColors.Accent.copy(alpha = 0.16f)
                            else -> Color.Transparent
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (idx == selectedIndex) Modifier.focusRequester(initialFocusRequester) else Modifier)
                            .dpadFocusable(
                                shape = JawShapes.Medium,
                                focusedBorderColor = JawColors.FocusBorder,
                                onClick = { onSelect(cat.id) },
                                onFocusStateChange = { isFocused = it }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = cat.name,
                                color = if (isSelected) JawColors.Accent else JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (cat.count > 0) {
                                    Text(
                                        text = "${cat.count}",
                                        color = JawColors.TextMuted,
                                        fontSize = JawText.Caption,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = JawColors.Accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    shape = JawShapes.Medium,
                    color = JawColors.SurfaceVariant,
                    modifier = Modifier.dpadFocusable(
                        shape = JawShapes.Medium,
                        focusedBorderColor = JawColors.FocusBorder,
                        onClick = onDismiss
                    )
                ) {
                    Text(
                        text = "Kapat",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.Body,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun JawMediaContentGrid(
    isLoading: Boolean,
    isListReady: Boolean,
    isLoadFailed: Boolean,
    /** İlk kurulum yarıda kaldıysa boş listede gösterilir. */
    unfinishedSetup: (@Composable () -> Unit)?,
    onRetry: () -> Unit,
    seriesList: List<SeriesStream>,
    filterControl: CatalogFilterControl,
    favoriteSeriesIds: Set<String>,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onSearchAllLive: () -> Unit,
    onSearchAllVod: () -> Unit,
    onSearchAllSeries: () -> Unit,
    currentSort: SortOption,
    onSortSelected: (SortOption) -> Unit,
    onSeriesClick: (SeriesStream) -> Unit,
    onSeriesFocus: (SeriesStream) -> Unit = {},
    isWideScreen: Boolean,
    isMobileCompact: Boolean,
    selectedCategory: String,
    positionStore: com.tivimax.player.ui.vm.CatalogPositionStore,
    lockChip: @Composable () -> Unit = {},
    isTvPane: Boolean = false
) {
    var isSortMenuOpen by remember { mutableStateOf(false) }

    // G-034: Dizi ızgarası kaydırma konumu ve sonsuz kaydırma sınırı bellekte saklanır; detaydan dönünce aynı yerden başlar
    val positionKey = (if (searchQuery.isBlank()) "series:$selectedCategory" else "series:$selectedCategory:q:$searchQuery") +
        filterControl.filter.positionSuffix
    val savedPosition = remember(positionKey) { positionStore.get(positionKey) }
    val gridState = androidx.compose.runtime.saveable.rememberSaveable(
        positionKey,
        saver = androidx.compose.foundation.lazy.grid.LazyGridState.Saver
    ) {
        androidx.compose.foundation.lazy.grid.LazyGridState(savedPosition?.firstIndex ?: 0, savedPosition?.offset ?: 0)
    }
    // Konum yeni liste gelince yeniden verilir ve ancak ondan sonra kaydedilir (bkz. VodMediaContentGrid)
    val isPositionRestored = remember(positionKey) { mutableStateOf(isListReady) }
    LaunchedEffect(positionKey, isListReady) {
        if (isPositionRestored.value || !isListReady) return@LaunchedEffect
        savedPosition?.let { gridState.scrollToItem(it.firstIndex, it.offset) }
        isPositionRestored.value = true
    }
    DisposableEffect(positionKey) {
        onDispose {
            if (isPositionRestored.value) {
                positionStore.save(positionKey, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
            }
        }
    }
    // G-034: TV'de dönüşte son açılan afişe odak ver
    val isTvForRestore = LocalIsTvDevice.current
    val restoreFocusKey = remember(positionKey) { if (isTvForRestore) positionStore.lastOpenedItemKey else null }
    val restoreFocusRequester = remember { FocusRequester() }
    LaunchedEffect(restoreFocusKey, seriesList.isEmpty()) {
        val targetKey = restoreFocusKey ?: return@LaunchedEffect
        if (seriesList.isEmpty()) return@LaunchedEffect
        val index = seriesList.indexOfFirst { "series_${it.seriesId}_${it.num}" == targetKey }
        if (index >= 0) {
            withFrameNanos { }
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                gridState.scrollToItem(index)
            }
            withFrameNanos { }
            if (!restoreFocusRequester.requestFocusSafely()) {
                withFrameNanos { }
                restoreFocusRequester.requestFocusSafely()
            }
        } else if (filterControl.filter.isActive) {
            // Az önce izlenen içerik artık süzgece uymuyor; odak boşta kalmasın
            filterControl.buttonFocus.requestFocusSafely()
        }
        positionStore.lastOpenedItemKey = null
    }

    val configuration = LocalConfiguration.current
    val gridCells = when {
        isMobileCompact -> GridCells.Fixed(3)
        isTvPane -> GridCells.Fixed(TV_CATALOG_COLUMNS)
        !isTvForRestore && isWideScreen -> GridCells.Adaptive(minSize = 136.dp)
        else -> GridCells.Fixed((configuration.screenWidthDp / 155).coerceIn(4, 7))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if ((!isMobileCompact && !isTvPane) || searchQuery.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isMobileCompact) 12.dp else 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (searchQuery.isNotBlank()) {
                    Surface(
                        shape = JawShapes.Pill,
                        color = JawColors.Accent.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = JawColors.Accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "\"$searchQuery\" (${seriesList.size} dizi)",
                                color = JawColors.TextPrimary,
                                fontSize = JawText.Secondary,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .dpadFocusable(
                                        shape = CircleShape,
                                        focusedBorderColor = JawColors.FocusBorder,
                                        onClick = onClearSearch
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Filtreyi temizle",
                                    tint = JawColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "${seriesList.size} dizi",
                        color = JawColors.TextMuted,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (!isMobileCompact && !isTvPane) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lockChip()

                        ActionChipButton(
                            text = filterControl.label,
                            icon = Icons.Default.FilterAlt,
                            isSelected = filterControl.filter.isActive,
                            onClick = filterControl.onOpen,
                            modifier = Modifier.focusRequester(filterControl.buttonFocus)
                        )

                        if (!CatalogGroups.isGroup(selectedCategory) || searchQuery.isNotBlank()) Box {
                            val sortLabel = when (currentSort) {
                                SortOption.ADDED_DESC -> "Eklenme"
                                SortOption.RATING_DESC -> "Puan"
                                SortOption.NAME_ASC -> "A - Z"
                                SortOption.NAME_DESC -> "Z - A"
                                SortOption.DEFAULT -> "Sırala"
                            }

                            ActionChipButton(
                                text = sortLabel,
                                icon = Icons.AutoMirrored.Filled.Sort,
                                onClick = { isSortMenuOpen = true }
                            )

                            SeriesSortDropdownMenu(
                                expanded = isSortMenuOpen,
                                currentSort = currentSort,
                                onSelect = {
                                    onSortSelected(it)
                                    isSortMenuOpen = false
                                },
                                onDismiss = { isSortMenuOpen = false }
                            )
                        }
                    }
                }
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(32.dp))
            }
        } else if (seriesList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (filterControl.isHidingAll) {
                        CatalogFilterEmptyState(isSeries = true, onClear = filterControl.onClear)
                    } else if (searchQuery.isNotBlank()) {
                        JawEmptyState(
                            icon = Icons.Default.SearchOff,
                            title = "\"$searchQuery\" için sonuç yok",
                            message = "Başka bir kelime dene."
                        )
                    } else if (CatalogGroups.isGroup(selectedCategory)) {
                        CatalogGroupEmptyState(selectedCategory, isSeries = true)
                    } else if (isLoadFailed) {
                        JawEmptyState(
                            icon = Icons.Default.WifiOff,
                            title = "İçerik yüklenemedi",
                            message = "Bağlantını kontrol edip tekrar dene.",
                            actionLabel = "Tekrar dene",
                            onAction = onRetry
                        )
                    } else if (selectedCategory == "all" && unfinishedSetup != null) {
                        unfinishedSetup()
                    } else {
                        JawEmptyState(
                            icon = Icons.Default.FolderOpen,
                            // G-082: Listede hiç dizi yoksa (ör. M3U liste) bunu açıkça söyle
                            title = if (selectedCategory == "all") "Bu listede dizi yok" else "Bu kategoride içerik yok"
                        )
                    }
                    if (searchQuery.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        GlobalSearchOptionsCard(
                            query = searchQuery,
                            currentScope = "series",
                            isAllCategory = selectedCategory == "all",
                            onSearchAllLive = onSearchAllLive,
                            onSearchAllVod = onSearchAllVod,
                            onSearchAllSeries = onSearchAllSeries
                        )
                    }
                }
            }
        } else {
            val restoreTargetIndex = remember(seriesList, restoreFocusKey) {
                if (restoreFocusKey == null) -1
                else seriesList.indexOfFirst { "series_${it.seriesId}_${it.num}" == restoreFocusKey }
            }
            val gridSpacing = if (isMobileCompact) 10.dp else 12.dp
            val gridHorizontalPadding = if (isMobileCompact) JawSizes.ScreenEdge else 8.dp
            var isGridFocused by remember { mutableStateOf(false) }
            KeepScrollPosition(gridState, seriesList, isGridFocused)
            LazyVerticalGrid(
                columns = gridCells,
                state = gridState,
                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 6.dp, start = gridHorizontalPadding, end = gridHorizontalPadding, bottom = 96.dp),
                modifier = Modifier.fillMaxSize().onFocusChanged { isGridFocused = it.hasFocus }
            ) {
                itemsIndexed(
                    items = seriesList,
                    key = { _, it -> "series_grid_${it.seriesId}" },
                    contentType = { _, _ -> "series_card" }
                ) { idx, series ->
                    val itemKey = "series_${series.seriesId}_${series.num}"
                    JawMediaCard(
                        series = series,
                        isFavorite = favoriteSeriesIds.contains(series.seriesId.toString()),
                        onFocusChange = { if (it) onSeriesFocus(series) },
                        onClick = {
                            positionStore.lastOpenedItemKey = itemKey
                            onSeriesClick(series)
                        },
                        modifier = if (idx == restoreTargetIndex) {
                            Modifier.focusRequester(restoreFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                }


                if (searchQuery.isNotBlank()) {
                    item(key = "series_global_search", span = { GridItemSpan(maxLineSpan) }) {
                        GlobalSearchOptionsCard(
                            query = searchQuery,
                            currentScope = "series",
                            isAllCategory = selectedCategory == "all",
                            onSearchAllLive = onSearchAllLive,
                            onSearchAllVod = onSearchAllVod,
                            onSearchAllSeries = onSearchAllSeries
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JawMediaCard(
    series: SeriesStream,
    isFavorite: Boolean = false,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val releaseYear = series.releaseDate?.take(4)?.ifBlank { "" } ?: ""
    val genreText = series.genre?.split(",")?.firstOrNull()?.trim()?.ifBlank { "" } ?: ""
    val subText = listOf(releaseYear, genreText).filter { it.isNotBlank() }.joinToString(" · ")

    MediaPosterCardBox(
        imageUrl = series.cover,
        title = series.name,
        subtitle = subText,
        rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
        isFavorite = isFavorite,
        onFocusChange = onFocusChange,
        onClick = onClick,
        modifier = modifier
    )
}
