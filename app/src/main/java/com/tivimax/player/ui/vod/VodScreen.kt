@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.tivimax.player.ui.vod

import com.tivimax.player.ui.catalog.rememberShelfFocusRestore
import com.tivimax.player.ui.vm.ShelfTarget
import com.tivimax.player.ui.catalog.rememberShelfListState
import com.tivimax.player.ui.catalog.KeepScrollPosition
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.tivimax.player.data.model.SortOption
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.ActionChipButton
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.CategoryManagementDialog
import com.tivimax.player.ui.components.CategorySidebar
import com.tivimax.player.ui.components.CategoryUiItem
import com.tivimax.player.ui.components.GlobalSearchOptionsCard
import com.tivimax.player.ui.components.MediaCategoryBottomSheet
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.MediaPosterCardBox
import com.tivimax.player.ui.components.ParentalLockChip
import com.tivimax.player.ui.components.ParentalLockRow
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.isWideLayout
import com.tivimax.player.ui.design.jawPanel
import com.tivimax.player.ui.main.ShelfSectionHeader
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.ui.catalog.TV_SHELF_MAX_ITEMS
import com.tivimax.player.ui.catalog.TvPinnedShelfScroll
import com.tivimax.player.ui.catalog.TvPosterShelf
import com.tivimax.player.ui.catalog.TV_CATALOG_COLUMNS
import com.tivimax.player.ui.catalog.TvCatalogLayout
import com.tivimax.player.ui.catalog.CatalogGroupEmptyState
import com.tivimax.player.ui.catalog.CatalogFilter
import com.tivimax.player.ui.catalog.CatalogFilterControl
import com.tivimax.player.ui.catalog.CatalogFilterDialog
import com.tivimax.player.ui.catalog.CatalogFilterEmptyState
import com.tivimax.player.ui.catalog.CatalogFilterIconButton
import com.tivimax.player.ui.catalog.CatalogFilterMemory
import com.tivimax.player.ui.catalog.CatalogGroups
import com.tivimax.player.ui.catalog.CatalogReader
import com.tivimax.player.ui.catalog.rememberFilteredCatalog
import com.tivimax.player.ui.catalog.UnfinishedSetupState
import com.tivimax.player.ui.catalog.isSetupUnfinished
import com.tivimax.player.data.preferences.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class VodShelfData(
    val topRated: List<VodStream> = emptyList(),
    val categories: List<Pair<CategoryUiItem, List<VodStream>>> = emptyList(),
    val countsByCat: Map<String, Int> = emptyMap(),
    val isReady: Boolean = false
)

/** Son hesaplanan raflar. Ekrana dönünce liste aynıysa bekleme simgesi olmadan hemen çizilir. */
private var lastShelfData: Triple<List<VodStream>, List<CategoryUiItem>, VodShelfData>? = null

private val filterMemory = CatalogFilterMemory<VodStream>()

internal fun releaseVodShelfData() {
    lastShelfData = null
    filterMemory.last = null
}

/** Kategori raflarını arka planda hazırlar. */
@Composable
private fun rememberVodShelfData(movies: List<VodStream>, uiCategories: List<CategoryUiItem>): VodShelfData {
    val shelfData by produceState(
        initialValue = lastShelfData
            ?.takeIf { it.first === movies && it.second == uiCategories }
            ?.third ?: VodShelfData(),
        movies,
        uiCategories
    ) {
        val cached = lastShelfData
        if (cached != null && cached.first === movies && cached.second == uiCategories) {
            value = cached.third
            return@produceState
        }
        val computed = withContext(Dispatchers.Default) {
            val grouped = movies.groupBy { it.categoryId }
            VodShelfData(
                topRated = movies
                    .distinctBy { it.streamId }
                    .sortedByDescending {
                        it.rating?.replace(',', '.')?.toFloatOrNull()
                            ?: (it.rating5Based?.toFloat()?.times(2f) ?: 0f)
                    }
                    .take(18),
                categories = uiCategories.mapNotNull { cat ->
                    val list = grouped[cat.id]?.distinctBy { it.streamId }?.take(16)
                    if (!list.isNullOrEmpty()) cat to list else null
                },
                countsByCat = grouped.mapValues { it.value.size },
                isReady = true
            )
        }
        lastShelfData = Triple(movies, uiCategories, computed)
        value = computed
    }
    return shelfData
}

@Composable
fun VodScreen(viewModel: MainViewModel) {
    val categories by viewModel.visibleVodCategories.collectAsState()
    val movies by viewModel.vodStreams.collectAsState()
    val selectedCategory by viewModel.selectedVodCategory.collectAsState()
    val isLoading by viewModel.vodLoading.collectAsState()
    val currentSort by viewModel.vodSortOption.collectAsState()
    val watchProgressMap by viewModel.watchProgressMap.collectAsState()

    val searchQuery by viewModel.vodSearchQuery.collectAsState()
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showCategorySheet by remember { mutableStateOf(false) }
    var mobileSortMenuOpen by remember { mutableStateOf(false) }

    val isTvDevice = LocalIsTvDevice.current
    val isWideScreen = isWideLayout()
    val isMobilePortrait = !isTvDevice && !isWideScreen

    val totalVodCount = remember(categories) {
        categories.firstOrNull { it.categoryId == "all" }?.itemCount
            ?: categories.filter { it.categoryId != "all" }.sumOf { it.itemCount }
    }
    val selectedCategoryItem = remember(categories, selectedCategory) {
        if (selectedCategory == "all" || selectedCategory.isEmpty()) null
        else categories.firstOrNull { it.categoryId == selectedCategory }
    }
    val selectedCategoryName = if (selectedCategory == "all" || selectedCategory.isEmpty()) {
        "Tüm filmler"
    } else {
        CatalogGroups.nameOf(selectedCategory) ?: selectedCategoryItem?.categoryName ?: "Tüm filmler"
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
                    icon = Icons.Default.Movie,
                    iconTint = JawColors.Accent
                )
            }
    }

    val hasActiveCategory = selectedCategory != "all" && selectedCategory.isNotEmpty()
    val hasSearch = searchQuery.isNotBlank()
    val isCatalogGroup = CatalogGroups.isGroup(selectedCategory)
    // Kilit kapanınca ya da kategori gizlenince seçim boş ekranda kalmasın
    val isSelectionGone = hasActiveCategory && !isCatalogGroup && categories.isNotEmpty() && selectedCategoryItem == null
    LaunchedEffect(isSelectionGone) {
        if (isSelectionGone) viewModel.loadVodStreams("all")
    }

    // Kategoriden raflara dönerken bütün liste okunana dek eski kategorinin listesi durur; raflar onunla çizilmez
    val listKey by viewModel.vodStreamsKey.collectAsState()
    val isListReady = listKey?.first == selectedCategory && listKey?.second.isNullOrBlank()

    val filter by viewModel.catalogFilters.movies.collectAsState()
    val seenForFilter = remember(watchProgressMap) {
        watchProgressMap.values.filter { it.isWatched }.mapTo(HashSet<Int>()) { it.streamId }
    }
    val seenIds: Set<Int> = if (filter.hideSeen) seenForFilter else emptySet()
    val filtered = rememberFilteredCatalog(movies, filter, seenIds, filterMemory) { CatalogReader.movies() }
    val filteredMovies = filtered.items
    val isGridLoading = isLoading || (!filtered.isReady && filteredMovies.isEmpty())

    // Liste değişince (kategori, sıralama, kilit, süzgeç) eski seçim şeritte kalmasın
    var selectedHeroMovie by remember(filteredMovies) { mutableStateOf<VodStream?>(null) }
    val featuredMovie = remember(filteredMovies) {
        filteredMovies.firstOrNull { !it.streamIcon.isNullOrBlank() }
    }

    // Izgarada arama da olabilir: liste hem kategoriye hem aramaya ait olmalı
    val isGridListReady = listKey?.first == selectedCategory && listKey?.second == searchQuery && filtered.isReady

    val prefersShelfMode by viewModel.vodUseShelfMode.collectAsState()
    val tvCatalogLayout by viewModel.tvCatalogLayout.collectAsState()
    // TV'de tek düzen vardır ve yalnız Ayarlar'dan değişir; ekrandaki düzen düğmeleri telefon ve tablete aittir
    val useShelfMode = if (isTvDevice) tvCatalogLayout == UserPreferences.TV_CATALOG_SHELVES else prefersShelfMode
    val favoriteVodIds by viewModel.favoriteVodIds.collectAsState()
    // Kategorilerin üstünde duran hazır gruplar: son izlenenler, favoriler, son eklenenler
    val hasAddedDates = viewModel.activePlaylist.collectAsState().value?.isM3u != true
    val groupRows = remember(favoriteVodIds.size, hasAddedDates) { CatalogGroups.rows(favoriteVodIds.size, hasAddedDates) }
    val recentMovies by viewModel.recentMovies.collectAsState()
    val hasAdultVod by viewModel.hasAdultVodCategory.collectAsState()
    var shelfSortMenuOpen by remember { mutableStateOf(false) }
    var showShelfCategoryPicker by remember { mutableStateOf(false) }

    var showFilter by remember { mutableStateOf(false) }
    val filterFocus = remember { FocusRequester() }
    var isFilterFocusWanted by remember { mutableStateOf(false) }
    val applyFilter: (CatalogFilter) -> Unit = { next ->
        if (next != filter) {
            viewModel.catalogFilters.movies.value = next
            // Süzgeç açılıp kapanınca düzen değişebilir ve odaktaki öğe kaybolur; düğme her düzende vardır.
            // Raflara dönülürken açılmış raf varsa odak oraya gider.
            isFilterFocusWanted = isTvDevice && (next.isActive || !useShelfMode || hasActiveCategory || hasSearch ||
                viewModel.catalogPositions.openedShelf("vod") == null)
        }
    }
    val returnToShelves: () -> Unit = {
        if (filter.isActive) {
            viewModel.catalogFilters.movies.value = CatalogFilter()
            isFilterFocusWanted = isTvDevice && viewModel.catalogPositions.openedShelf("vod") == null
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
        hasSource = movies.isNotEmpty()
    )
    if (showFilter) {
        CatalogFilterDialog(
            source = movies,
            filter = filter,
            seenIds = seenForFilter,
            isSeries = false,
            newReader = { CatalogReader.movies() },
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
            hasSearch -> viewModel.setVodSearchQuery("")
            hasActiveCategory -> {
                // Süzgeç sürerken raflar yerine bütün listenin ızgarası gelir; odaktaki afiş onda olmayabilir
                if (isTvDevice && isFilteringShelves) isFilterFocusWanted = true
                viewModel.loadVodStreams("all")
            }
            isFilteringShelves -> returnToShelves()
        }
    }

    // Kategori seçmek aramayı bitirir; arama dolu kalırsa liste arama sonucunda takılırdı
    val selectCategory: (String) -> Unit = { id ->
        viewModel.setVodSearchQuery("")
        viewModel.loadVodStreams(id)
    }

    if (showCategorySheet) {
        MediaCategoryBottomSheet(
            title = "Film türleri",
            groups = groupRows,
            categories = uiCategories,
            selectedCategoryId = selectedCategory,
            totalCount = totalVodCount,
            onCategorySelected = selectCategory,
            onDismissRequest = { showCategorySheet = false }
        )
    }

    if (showShelfCategoryPicker) {
        VodCategoryPickerDialog(
            title = "Film kategorileri",
            allLabel = "Tüm filmler",
            totalCount = totalVodCount,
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

    if (showCategoryDialog) {
        CategoryManagementDialog(
            viewModel = viewModel,
            initialTab = 1,
            onDismiss = { showCategoryDialog = false }
        )
    }

    if (isMobilePortrait) {
        // MOBİL FİLMLER DENEYİMİ: Kompakt tek satır üst araç çubuğu + 3 sütunlu kenardan kenara ızgara veya temiz editoryal raflar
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
            // Tek satırlık başparmak dostu üst araç çubuğu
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
                                contentDescription = "Tüm filmler",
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
                    if (!hasActiveCategory) ParentalLockChip(viewModel, hasAdultVod)

                    if (hasActiveCategory) categoryPill()

                    // Sıralama ikonu (44.dp)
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
                        VodSortDropdownMenu(
                            expanded = mobileSortMenuOpen,
                            currentSort = currentSort,
                            onSelect = {
                                viewModel.setVodSort(it)
                                mobileSortMenuOpen = false
                            },
                            onDismiss = { mobileSortMenuOpen = false }
                        )
                    }

                    CatalogFilterIconButton(filterControl)

                    // Raf / Izgara görünüm değiştirme ikonu (44.dp)
                    Box(
                        modifier = Modifier
                            .size(JawSizes.IconButton)
                            .clip(CircleShape)
                            .dpadFocusable(
                                shape = CircleShape,
                                focusedBorderColor = JawColors.FocusBorder,
                                onClick = {
                                    if (showMobileShelf) {
                                        viewModel.setVodUseShelfMode(false)
                                    } else {
                                        viewModel.setVodUseShelfMode(true)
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

            if (showMobileShelf && !isLoading && (movies.isNotEmpty() || !isListReady)) {
                // MOBİL RAF GÖRÜNÜMÜ (Kutusuz editoryal kategori şeritleri)
                val shelfData = if (isListReady) rememberVodShelfData(movies, uiCategories) else VodShelfData()

                if (!shelfData.isReady) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
                    }
                } else {
                    LazyColumn(
                        state = rememberShelfListState(viewModel.catalogPositions, "vod:raf"),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        fun categoryShelves(shelves: List<Pair<CategoryUiItem, List<VodStream>>>) {
                            itemsIndexed(shelves, key = { idx, pair -> "mob_vod_shelf_${pair.first.id}_$idx" }) { _, (cat, catMovies) ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MobileVodShelfHeader(
                                        title = cat.name,
                                        onSeeAllClick = { viewModel.loadVodStreams(cat.id) }
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(horizontal = JawSizes.ScreenEdge),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        itemsIndexed(catMovies, key = { idx, it -> "mob_shelf_${cat.id}_${it.streamId}_$idx" }) { _, movie ->
                                            val prog = watchProgressMap[movie.streamId.toString()]
                                            val progFraction = if (prog != null && !prog.isWatched && prog.durationMs > 0L) {
                                                (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
                                            } else 0f
                                            Box(modifier = Modifier.width(116.dp)) {
                                                MediaPosterCard(
                                                    imageUrl = movie.streamIcon,
                                                    title = movie.name,
                                                    subtitle = "",
                                                    rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                                    watchProgress = progFraction,
                                                    isFavorite = favoriteVodIds.contains(movie.streamId.toString()),
                                                    onFocusChange = { if (it) viewModel.prefetchVodDetail(movie) },
                                                    onClick = { viewModel.loadVodDetail(movie) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (recentMovies.isNotEmpty()) categoryShelves(listOf(groupRows.first() to recentMovies))

                        if (shelfData.topRated.isNotEmpty()) {
                            item(key = "mob_vod_shelf_top") {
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
                                        itemsIndexed(shelfData.topRated, key = { idx, it -> "mob_top_vod_${it.streamId}_$idx" }) { _, movie ->
                                            val prog = watchProgressMap[movie.streamId.toString()]
                                            val progFraction = if (prog != null && !prog.isWatched && prog.durationMs > 0L) {
                                                (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
                                            } else 0f
                                            Box(modifier = Modifier.width(124.dp)) {
                                                MediaPosterCard(
                                                    imageUrl = movie.streamIcon,
                                                    title = movie.name,
                                                    subtitle = "",
                                                    rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                                    watchProgress = progFraction,
                                                    isFavorite = favoriteVodIds.contains(movie.streamId.toString()),
                                                    onFocusChange = { if (it) viewModel.prefetchVodDetail(movie) },
                                                    onClick = { viewModel.loadVodDetail(movie) }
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
                    VodMediaContentGrid(
                        viewModel = viewModel,
                        filteredMovies = filteredMovies,
                        featuredMovie = featuredMovie,
                        selectedHeroMovie = selectedHeroMovie,
                        onSelectHeroMovie = { selectedHeroMovie = it },
                        watchProgressMap = watchProgressMap,
                        favoriteVodIds = favoriteVodIds,
                        searchQuery = searchQuery,
                        selectedCategory = selectedCategory,
                        currentSort = currentSort,
                        isLoading = isGridLoading,
                        filterControl = filterControl,
                        isListReady = isGridListReady,
                        isWideScreen = false,
                        isMobileCompact = true
                    )
                }
            }
        }
    } else if (isTvDevice && !useShelfMode) {
        TvCatalogLayout(
            title = if (hasSearch) "Arama sonuçları" else selectedCategoryName,
            countText = if (isGridListReady && !isLoading) "${filteredMovies.size} film" else "",
            allLabel = "Tüm filmler",
            totalCount = totalVodCount,
            groups = groupRows,
            categories = uiCategories,
            selectedCategoryId = selectedCategory,
            isContentReady = isGridListReady && !isLoading,
            isSearching = hasSearch,
            onCategorySelected = selectCategory,
            onManageCategories = { showCategoryDialog = true },
            categoryFooter = { ParentalLockRow(viewModel, hasAdultVod) },
            actions = {
                VodTonalPill(label = "Ara", icon = Icons.Default.Search, onClick = { viewModel.navigateTo(Screen.Search) })
                VodTonalPill(
                    label = filterControl.label,
                    icon = Icons.Default.FilterAlt,
                    isActive = filter.isActive,
                    modifier = Modifier.focusRequester(filterFocus),
                    onClick = filterControl.onOpen
                )
                // Hazır grupların kendi sırası vardır; sıralama onları değiştirmez
                if (!isCatalogGroup || hasSearch) VodTonalPill(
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
                VodSortDropdownMenu(
                    expanded = shelfSortMenuOpen,
                    currentSort = currentSort,
                    onSelect = {
                        viewModel.setVodSort(it)
                        shelfSortMenuOpen = false
                    },
                    onDismiss = { shelfSortMenuOpen = false }
                )
            }
        ) {
            VodMediaContentGrid(
                viewModel = viewModel,
                filteredMovies = filteredMovies,
                featuredMovie = null,
                selectedHeroMovie = null,
                onSelectHeroMovie = {},
                watchProgressMap = watchProgressMap,
                favoriteVodIds = favoriteVodIds,
                searchQuery = searchQuery,
                selectedCategory = selectedCategory,
                currentSort = currentSort,
                isLoading = isGridLoading,
                filterControl = filterControl,
                isListReady = isGridListReady,
                isWideScreen = true,
                isMobileCompact = false,
                isTvPane = true
            )
        }
    } else if (useShelfMode && !hasActiveCategory && !hasSearch && !filter.isActive && !isLoading && (movies.isNotEmpty() || !isListReady)) {
        // TV & GENİŞ EKRAN SİNEMA RAF GÖRÜNÜMÜ (Gruplama ve puan sıralaması Default dispatcher'da)
        val shelfData = if (isListReady) rememberVodShelfData(movies, uiCategories) else VodShelfData()
        val topRatedMovies = shelfData.topRated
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
                        text = "Filmler",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.ScreenTitle,
                        fontWeight = FontWeight.Bold
                    )
                    if (totalVodCount > 0) {
                        Text(
                            text = "$totalVodCount film",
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
                    if (!isTvDevice) VodTonalPill(
                        label = "Kategoriler",
                        icon = Icons.Default.Folder,
                        onClick = { showShelfCategoryPicker = true }
                    )

                    ParentalLockChip(viewModel, hasAdultVod)

                    VodTonalPill(
                        label = "Ara",
                        icon = Icons.Default.Search,
                        onClick = { viewModel.navigateTo(Screen.Search) }
                    )

                    VodTonalPill(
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
                        VodTonalPill(
                            label = sortLabel,
                            icon = Icons.AutoMirrored.Filled.Sort,
                            isActive = currentSort != SortOption.DEFAULT,
                            onClick = { shelfSortMenuOpen = true }
                        )
                        VodSortDropdownMenu(
                            expanded = shelfSortMenuOpen,
                            currentSort = currentSort,
                            onSelect = {
                                viewModel.setVodSort(it)
                                shelfSortMenuOpen = false
                            },
                            onDismiss = { shelfSortMenuOpen = false }
                        )
                    }


                    if (!isTvDevice) VodTonalPill(
                        label = "Klasik liste",
                        icon = Icons.AutoMirrored.Filled.MenuOpen,
                        onClick = { viewModel.setVodUseShelfMode(false) }
                    )

                    VodTonalPill(
                        label = "Düzenle",
                        icon = Icons.Default.Tune,
                        muted = true,
                        onClick = { showCategoryDialog = true }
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
        val shelfListState = rememberShelfListState(viewModel.catalogPositions, "vod:raf")
        val shelfIds = remember(shelfData, recentMovies.isNotEmpty()) {
            listOfNotNull(
                CatalogGroups.RECENTS.takeIf { recentMovies.isNotEmpty() },
                ShelfTarget.TOP_SHELF.takeIf { topRatedMovies.isNotEmpty() }
            ) + shelfData.categories.map { it.first.id }
        }
        val shelfFocus = rememberShelfFocusRestore("vod", viewModel.catalogPositions, isTvDevice, shelfListState, shelfIds)
        TvPinnedShelfScroll(enabled = isTvDevice) {
        LazyColumn(
            state = shelfListState,
            modifier = Modifier
                .fillMaxSize(),
            contentPadding = PaddingValues(top = 10.dp, bottom = if (isTvDevice) 320.dp else 40.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTvDevice) 18.dp else 22.dp)
        ) {
            // Dingin çerçevesiz üst kontrol şeridi
            if (!isTvDevice) {
                item(key = "vod_shelf_controls") {
                    Box(modifier = Modifier.padding(horizontal = JawSizes.ScreenEdge)) { shelfControls() }
                }
            }

            fun categoryShelves(shelves: List<Pair<CategoryUiItem, List<VodStream>>>) {
                itemsIndexed(shelves, key = { idx, pair -> "vod_shelf_${pair.first.id}_$idx" }) { _, (cat, catMovies) ->
                    val catTotalCount = cat.count.takeIf { it > 0 } ?: shelfData.countsByCat[cat.id]
                    if (isTvDevice) {
                        TvPosterShelf(
                            title = cat.name,
                            count = catTotalCount,
                            items = catMovies.take(TV_SHELF_MAX_ITEMS),
                            itemKey = { _, it -> "shelf_${cat.id}_${it.streamId}" },
                            posterWidth = shelfPosterWidth,
                            onSeeAllClick = {
                                shelfFocus.remember(cat.id, null)
                                viewModel.loadVodStreams(cat.id)
                            },
                            restoreIndex = shelfFocus.target?.indexIn(cat.id, catMovies.map { it.streamId }),
                            onFocusRestored = shelfFocus::done
                        ) { movie ->
                            VodShelfPoster(movie, watchProgressMap, favoriteVodIds, viewModel) {
                                shelfFocus.remember(cat.id, movie.streamId)
                            }
                        }
                    } else
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ShelfSectionHeader(
                            title = cat.name,
                            count = catTotalCount,
                            onSeeAllClick = { viewModel.loadVodStreams(cat.id) }
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(horizontal = JawSizes.ScreenEdge, vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().focusRestorer()
                        ) {
                            itemsIndexed(catMovies, key = { idx, it -> "shelf_${cat.id}_${it.streamId}_$idx" }) { _, movie ->
                                val prog = watchProgressMap[movie.streamId.toString()]
                                val progFraction = if (prog != null && !prog.isWatched && prog.durationMs > 0L) {
                                    (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                Box(modifier = Modifier.width(shelfPosterWidth)) {
                                    MediaPosterCard(
                                        imageUrl = movie.streamIcon,
                                        title = movie.name,
                                        subtitle = "",
                                        rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                        watchProgress = progFraction,
                                        isFavorite = favoriteVodIds.contains(movie.streamId.toString()),
                                        onFocusChange = { if (it) viewModel.prefetchVodDetail(movie) },
                                        onClick = { viewModel.loadVodDetail(movie) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (recentMovies.isNotEmpty()) categoryShelves(listOf(groupRows.first() to recentMovies))

            if (topRatedMovies.isNotEmpty() && isTvDevice) {
                item(key = "vod_shelf_top") {
                    TvPosterShelf(
                        title = "Öne çıkanlar",
                        count = null,
                        items = topRatedMovies.take(TV_SHELF_MAX_ITEMS),
                        itemKey = { _, it -> "top_vod_${it.streamId}" },
                        posterWidth = topPosterWidth,
                        onSeeAllClick = null,
                        restoreIndex = shelfFocus.target?.indexIn(ShelfTarget.TOP_SHELF, topRatedMovies.map { it.streamId }),
                        onFocusRestored = shelfFocus::done
                    ) { movie ->
                        VodShelfPoster(movie, watchProgressMap, favoriteVodIds, viewModel) {
                            shelfFocus.remember(ShelfTarget.TOP_SHELF, movie.streamId)
                        }
                    }
                }
            } else if (topRatedMovies.isNotEmpty()) {
                item(key = "vod_shelf_top") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(horizontal = JawSizes.ScreenEdge, vertical = 4.dp),
                        modifier = Modifier.fillMaxWidth().focusRestorer()
                    ) {
                        itemsIndexed(topRatedMovies, key = { idx, it -> "top_vod_${it.streamId}_$idx" }) { _, movie ->
                            val prog = watchProgressMap[movie.streamId.toString()]
                            val progFraction = if (prog != null && !prog.isWatched && prog.durationMs > 0L) {
                                (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Box(modifier = Modifier.width(topPosterWidth)) {
                                MediaPosterCard(
                                    imageUrl = movie.streamIcon,
                                    title = movie.name,
                                    subtitle = "",
                                    rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                    watchProgress = progFraction,
                                    isFavorite = favoriteVodIds.contains(movie.streamId.toString()),
                                    onFocusChange = { if (it) viewModel.prefetchVodDetail(movie) },
                                    onClick = { viewModel.loadVodDetail(movie) }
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
                    title = "Türler",
                    totalCount = totalVodCount,
                    allLabel = "Tüm filmler",
                    onFilterClick = { showCategoryDialog = true },
                    tvFocusBehavior = isTvDevice,
                    footer = if (isTvDevice) {
                        {
                            ParentalLockRow(viewModel, hasAdultVod)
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
                                        viewModel.setVodUseShelfMode(true)
                                        if (hasSearch) viewModel.setVodSearchQuery("")
                                        if (hasActiveCategory) viewModel.loadVodStreams("all")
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
                        VodTonalPill(
                            label = "Kategoriler",
                            icon = Icons.AutoMirrored.Filled.MenuOpen,
                            muted = true,
                            onClick = { viewModel.setVodUseShelfMode(false) }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    VodMediaContentGrid(
                        viewModel = viewModel,
                        filteredMovies = filteredMovies,
                        featuredMovie = featuredMovie,
                        selectedHeroMovie = selectedHeroMovie,
                        onSelectHeroMovie = { selectedHeroMovie = it },
                        watchProgressMap = watchProgressMap,
                        favoriteVodIds = favoriteVodIds,
                        searchQuery = searchQuery,
                        selectedCategory = selectedCategory,
                        currentSort = currentSort,
                        isLoading = isGridLoading,
                        filterControl = filterControl,
                        isListReady = isGridListReady,
                        isWideScreen = true,
                        isMobileCompact = false
                    )
                }
            }
        }
    }
}

@Composable
private fun VodShelfPoster(
    movie: VodStream,
    watchProgressMap: Map<String, com.tivimax.player.data.preferences.WatchProgress>,
    favoriteVodIds: Set<String>,
    viewModel: MainViewModel,
    onOpen: () -> Unit
) {
    val prog = watchProgressMap[movie.streamId.toString()]
    val progFraction = if (prog != null && !prog.isWatched && prog.durationMs > 0L) {
        (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    MediaPosterCard(
        imageUrl = movie.streamIcon,
        title = movie.name,
        subtitle = "",
        rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
        watchProgress = progFraction,
        isFavorite = favoriteVodIds.contains(movie.streamId.toString()),
        onFocusChange = { if (it) viewModel.prefetchVodDetail(movie) },
        onClick = {
            onOpen()
            viewModel.loadVodDetail(movie)
        }
    )
}

@Composable
private fun MobileVodShelfHeader(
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
private fun VodTonalPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
private fun VodSortDropdownMenu(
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
private fun VodCategoryPickerDialog(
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
                itemsIndexed(allItems, key = { idx, item -> "vod_pick_${item.id}_$idx" }) { idx, cat ->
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
private fun VodMediaContentGrid(
    viewModel: MainViewModel,
    filteredMovies: List<VodStream>,
    featuredMovie: VodStream?,
    selectedHeroMovie: VodStream?,
    onSelectHeroMovie: (VodStream) -> Unit,
    watchProgressMap: Map<String, WatchProgress>,
    favoriteVodIds: Set<String>,
    searchQuery: String,
    selectedCategory: String,
    currentSort: SortOption,
    isLoading: Boolean,
    filterControl: CatalogFilterControl,
    isListReady: Boolean,
    isWideScreen: Boolean,
    isMobileCompact: Boolean,
    isTvPane: Boolean = false
) {
    var isSortMenuOpen by remember { mutableStateOf(false) }

    // G-034: Izgara kaydırma konumu bellekte saklanır; detaydan dönünce aynı yerden başlar
    val positionStore = viewModel.catalogPositions
    val positionKey = vodPositionKey(selectedCategory, searchQuery) + filterControl.filter.positionSuffix
    val savedPosition = remember(positionKey) { positionStore.get(positionKey) }
    val gridState = androidx.compose.runtime.saveable.rememberSaveable(
        positionKey,
        saver = androidx.compose.foundation.lazy.grid.LazyGridState.Saver
    ) {
        androidx.compose.foundation.lazy.grid.LazyGridState(savedPosition?.firstIndex ?: 0, savedPosition?.offset ?: 0)
    }
    // Kategori değişince eski liste kısa süre ekranda kalır ve konum onun sonuna kırpılır: konum yeni liste gelince
    // yeniden verilir. Anahtar başına tutulur, çünkü kategoriden çıkarken "liste hazır" bilgisi çoktan yeni seçime aittir.
    val isPositionRestored = remember(positionKey) { mutableStateOf(isListReady) }
    LaunchedEffect(positionKey, isListReady) {
        if (isPositionRestored.value || !isListReady) return@LaunchedEffect
        savedPosition?.let { gridState.scrollToItem(it.firstIndex, it.offset) }
        isPositionRestored.value = true
    }
    DisposableEffect(positionKey) {
        onDispose {
            // Yeni liste gelmeden çıkılırsa kırpılmış konum kaydedilmez
            if (isPositionRestored.value) {
                positionStore.save(positionKey, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
            }
        }
    }
    // G-034: TV'de dönüşte son açılan afişe odak ver
    val isTvForRestore = LocalIsTvDevice.current
    val restoreFocusKey = remember(positionKey) { if (isTvForRestore) positionStore.lastOpenedItemKey else null }
    val restoreFocusRequester = remember { FocusRequester() }
    LaunchedEffect(restoreFocusKey, filteredMovies.isEmpty()) {
        val targetKey = restoreFocusKey ?: return@LaunchedEffect
        if (filteredMovies.isEmpty()) return@LaunchedEffect
        val index = filteredMovies.indexOfFirst { "${it.streamId}_${it.num}" == targetKey }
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
        // Mobilde üst çubuk zaten sıralama ve kategoriyi içerir; sadece arama aktifse temizleme hapı göster
        if ((!isMobileCompact && !isTvPane) || searchQuery.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isMobileCompact) 12.dp else 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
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
                                text = "\"$searchQuery\" (${filteredMovies.size} film)",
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
                                        onClick = { viewModel.setVodSearchQuery("") }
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
                        text = "${filteredMovies.size} film",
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
                        if (!isTvForRestore) {
                            val hasAdultVod by viewModel.hasAdultVodCategory.collectAsState()
                            ParentalLockChip(viewModel, hasAdultVod)
                        }

                        ActionChipButton(
                            text = filterControl.label,
                            icon = Icons.Default.FilterAlt,
                            isSelected = filterControl.filter.isActive,
                            onClick = filterControl.onOpen,
                            modifier = Modifier.focusRequester(filterControl.buttonFocus)
                        )

                        if (!CatalogGroups.isGroup(selectedCategory) || searchQuery.isNotBlank()) Box {
                            ActionChipButton(
                                text = when (currentSort) {
                                    SortOption.ADDED_DESC -> "Eklenme"
                                    SortOption.RATING_DESC -> "Puan"
                                    SortOption.NAME_ASC -> "A - Z"
                                    SortOption.NAME_DESC -> "Z - A"
                                    SortOption.DEFAULT -> "Sırala"
                                },
                                icon = Icons.AutoMirrored.Filled.Sort,
                                onClick = { isSortMenuOpen = true }
                            )

                            VodSortDropdownMenu(
                                expanded = isSortMenuOpen,
                                currentSort = currentSort,
                                onSelect = {
                                    viewModel.setVodSort(it)
                                    isSortMenuOpen = false
                                },
                                onDismiss = { isSortMenuOpen = false }
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // Liste daha okunmadıysa "film yok" yerine yükleniyor görünür
            if (isLoading || (filteredMovies.isEmpty() && viewModel.vodStreamsKey.collectAsState().value == null)) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = JawColors.Accent)
                }
            } else if (filteredMovies.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (filterControl.isHidingAll) {
                            CatalogFilterEmptyState(isSeries = false, onClear = filterControl.onClear)
                        } else if (searchQuery.isNotEmpty()) {
                            JawEmptyState(
                                icon = Icons.Default.SearchOff,
                                title = "\"$searchQuery\" için sonuç yok",
                                message = "Başka bir kelime dene."
                            )
                        } else if (CatalogGroups.isGroup(selectedCategory)) {
                            CatalogGroupEmptyState(selectedCategory, isSeries = false)
                        } else if (viewModel.vodLoadFailed.collectAsState().value) {
                            JawEmptyState(
                                icon = Icons.Default.WifiOff,
                                title = "İçerik yüklenemedi",
                                message = "Bağlantını kontrol edip tekrar dene.",
                                actionLabel = "Tekrar dene",
                                onAction = { viewModel.loadVodStreams(selectedCategory) }
                            )
                        } else if (selectedCategory == "all" && isSetupUnfinished(viewModel.activePlaylist.collectAsState().value)) {
                            UnfinishedSetupState(viewModel, "Filmler")
                        } else {
                            JawEmptyState(
                                icon = Icons.Default.FolderOpen,
                                title = if (selectedCategory == "all") "Bu listede film yok" else "Bu kategoride içerik yok"
                            )
                        }
                        if (searchQuery.isNotBlank()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            GlobalSearchOptionsCard(
                                query = searchQuery,
                                currentScope = "vod",
                                isAllCategory = selectedCategory == "all",
                                onSearchAllLive = { viewModel.searchAcrossAllLive(searchQuery) },
                                onSearchAllVod = { viewModel.searchAcrossAllVod(searchQuery) },
                                onSearchAllSeries = { viewModel.searchAcrossAllSeries(searchQuery) }
                            )
                        }
                    }
                }
            } else {
                val heroMovie = selectedHeroMovie ?: featuredMovie ?: filteredMovies.firstOrNull()

                Column(modifier = Modifier.fillMaxSize()) {
                    // Geniş ekranda çerçevesiz sakin öne çıkan şeridi
                    if (!isTvForRestore && isWideScreen && heroMovie != null && searchQuery.isBlank()) {
                        Surface(
                            shape = JawShapes.Large,
                            color = JawColors.SurfaceElevated.copy(alpha = 0.72f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(156.dp)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncShimmerImage(
                                    model = heroMovie.streamIcon,
                                    contentDescription = heroMovie.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(0.55f)
                                        .align(Alignment.CenterEnd)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    JawColors.Background,
                                                    JawColors.Background.copy(alpha = 0.90f),
                                                    JawColors.Background.copy(alpha = 0.45f),
                                                    Color.Transparent
                                                )
                                            )
                                        )
                                )

                                Column(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(0.65f)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        val rating = heroMovie.rating ?: heroMovie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) }
                                        if (!rating.isNullOrBlank() && rating != "0" && rating != "0.0") {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Default.Star, contentDescription = null, tint = JawColors.Gold, modifier = Modifier.size(13.dp))
                                                Text(rating, color = JawColors.Gold, fontSize = JawText.Caption, fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        Text(
                                            text = heroMovie.name,
                                            color = JawColors.TextPrimary,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Surface(
                                        shape = JawShapes.Medium,
                                        color = JawColors.Accent,
                                        modifier = Modifier
                                            .height(40.dp)
                                            .dpadFocusable(
                                                isAccentFilled = true,
                                                shape = JawShapes.Medium,
                                                onClick = { viewModel.loadVodDetail(heroMovie) }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = JawColors.OnAccent, modifier = Modifier.size(18.dp))
                                            Text("İzle", color = JawColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = JawText.Secondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val restoreTargetIndex = remember(filteredMovies, restoreFocusKey) {
                        if (restoreFocusKey == null) -1
                        else filteredMovies.indexOfFirst { "${it.streamId}_${it.num}" == restoreFocusKey }
                    }
                    val gridSpacing = if (isMobileCompact) 10.dp else 12.dp
                    val gridHorizontalPadding = if (isMobileCompact) JawSizes.ScreenEdge else 8.dp
                    var isGridFocused by remember { mutableStateOf(false) }
                    KeepScrollPosition(gridState, filteredMovies, isGridFocused)
                    LazyVerticalGrid(
                        columns = gridCells,
                        state = gridState,
                        modifier = Modifier.fillMaxSize().onFocusChanged { isGridFocused = it.hasFocus },
                        contentPadding = PaddingValues(start = gridHorizontalPadding, end = gridHorizontalPadding, top = 6.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            items = filteredMovies,
                            key = { _, it -> "vod_grid_${it.streamId}" },
                            contentType = { _, _ -> "vod_movie" }
                        ) { idx, movie ->
                            val progress = watchProgressMap[movie.streamId.toString()]
                            val itemKey = "${movie.streamId}_${movie.num}"
                            val progFraction = if (progress != null && !progress.isWatched && progress.durationMs > 0 && progress.positionMs > 10_000L) {
                                (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            MediaPosterCardBox(
                                imageUrl = movie.streamIcon,
                                title = movie.name,
                                subtitle = "",
                                rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                watchProgress = progFraction,
                                isFavorite = favoriteVodIds.contains(movie.streamId.toString()),
                                onFocusChange = {
                                    if (it) {
                                        if (!isTvForRestore) onSelectHeroMovie(movie)
                                        viewModel.prefetchVodDetail(movie)
                                    }
                                },
                                onClick = {
                                    positionStore.lastOpenedItemKey = itemKey
                                    viewModel.loadVodDetail(movie)
                                },
                                modifier = if (idx == restoreTargetIndex) {
                                    Modifier.focusRequester(restoreFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                        }


                        // Arama yapıldığında ızgaranın en altında alternatif arama seçenekleri
                        if (searchQuery.isNotBlank()) {
                            item(key = "vod_global_search", span = { GridItemSpan(maxLineSpan) }) {
                                GlobalSearchOptionsCard(
                                    query = searchQuery,
                                    currentScope = "vod",
                                    isAllCategory = selectedCategory == "all",
                                    onSearchAllLive = { viewModel.searchAcrossAllLive(searchQuery) },
                                    onSearchAllVod = { viewModel.searchAcrossAllVod(searchQuery) },
                                    onSearchAllSeries = { viewModel.searchAcrossAllSeries(searchQuery) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MoviePosterCard(
    movie: VodStream,
    watchProgress: WatchProgress? = null,
    onFocused: (() -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progressFraction = if (watchProgress != null && watchProgress.durationMs > 0 && watchProgress.positionMs > 10_000L) {
        (watchProgress.positionMs.toFloat() / watchProgress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    MediaPosterCardBox(
        imageUrl = movie.streamIcon,
        title = movie.name,
        subtitle = "",
        rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
        watchProgress = progressFraction,
        isFavorite = false,
        onFocusChange = { if (it) onFocused?.invoke() },
        onClick = onClick,
        modifier = modifier
    )
}

/** G-034: Film ızgarası konum anahtarı: "vod:<kategoriId>" (aramada arama metni de eklenir). */
private fun vodPositionKey(selectedCategory: String, searchQuery: String): String =
    if (searchQuery.isBlank()) "vod:$selectedCategory" else "vod:$selectedCategory:q:$searchQuery"
