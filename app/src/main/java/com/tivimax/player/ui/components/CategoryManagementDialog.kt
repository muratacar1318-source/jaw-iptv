package com.tivimax.player.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tivimax.player.data.preferences.CategoryKind
import com.tivimax.player.ui.AdultFilter
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.design.*
import com.tivimax.player.ui.live.groups.GroupNameDialog
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

@Composable
fun CategoryManagementDialog(
    viewModel: MainViewModel,
    initialTab: Int = 0,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var canInteract by remember { mutableStateOf(false) }
    val firstTabFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    val isTv = LocalIsTvDevice.current
    val configuration = LocalConfiguration.current
    val isCompact = !isTv && configuration.screenWidthDp < 600

    val liveCats by viewModel.liveCategories.collectAsState()
    val vodCats by viewModel.vodCategories.collectAsState()
    val seriesCats by viewModel.seriesCategories.collectAsState()
    val isParentalUnlocked by viewModel.isParentalUnlocked.collectAsState()

    val hiddenCats by viewModel.hiddenCategories.collectAsState()
    val pinnedCats by viewModel.pinnedCategories.collectAsState()

    val safeLiveCats = remember(liveCats, isParentalUnlocked) {
        liveCats
            .filter { it.categoryId != "all" && (isParentalUnlocked || !AdultFilter.isAdult(it.categoryName)) }
            .distinctBy { it.categoryId }
    }
    val safeVodCats = remember(vodCats, isParentalUnlocked) {
        vodCats
            .filter { it.categoryId != "all" && (isParentalUnlocked || !AdultFilter.isAdult(it.categoryName)) }
            .distinctBy { it.categoryId }
    }
    val safeSeriesCats = remember(seriesCats, isParentalUnlocked) {
        seriesCats
            .filter { it.categoryId != "all" && (isParentalUnlocked || !AdultFilter.isAdult(it.categoryName)) }
            .distinctBy { it.categoryId }
    }

    val customNames by viewModel.categoryNames.collectAsState()
    // İşaret pencere kapanınca kalkar; açıkken satırlar yer değiştirmesin diye baştaki hâli kullanılır
    val newCats = remember { viewModel.newCategories.value }
    val shownNewCats = remember { HashSet<String>() }
    DisposableEffect(Unit) {
        onDispose { viewModel.acknowledgeNewCategories(shownNewCats) }
    }
    var renaming by remember { mutableStateOf<ManagedCategory?>(null) }
    val kind = when (selectedTab) {
        0 -> CategoryKind.LIVE
        1 -> CategoryKind.MOVIE
        else -> CategoryKind.SERIES
    }

    val currentRawCategories = remember(kind, safeLiveCats, safeVodCats, safeSeriesCats, customNames) {
        fun managed(id: String, name: String, count: Int) =
            ManagedCategory(id, customNames[kind.nameKey(id)] ?: name, name, count)
        when (kind) {
            CategoryKind.LIVE -> safeLiveCats.map { managed(it.categoryId, it.categoryName, it.itemCount) }
            CategoryKind.MOVIE -> safeVodCats.map { managed(it.categoryId, it.categoryName, it.itemCount) }
            CategoryKind.SERIES -> safeSeriesCats.map { managed(it.categoryId, it.categoryName, it.itemCount) }
        }
    }

    // Sıra açılıştaki sabitlemelere göredir; "Sabitle"ye basılan satır yerinden oynayıp odağı götürmesin
    val initialPinnedCats = remember { viewModel.pinnedCategories.value }
    // Kendiliğinden gizlenen yeni kategoriler aranmadan bulunsun diye en üstte durur
    val filteredCategories = remember(currentRawCategories, searchQuery, initialPinnedCats, newCats) {
        currentRawCategories
            .filter {
                searchQuery.isBlank() || TurkishStringNormalizer.matches(it.name, searchQuery) ||
                    TurkishStringNormalizer.matches(it.listName, searchQuery)
            }
            .sortedWith(
                compareByDescending<ManagedCategory> { it.id in newCats }.thenByDescending { it.id in initialPinnedCats }
            )
    }

    LaunchedEffect(currentRawCategories) {
        currentRawCategories.forEach { if (it.id in newCats) shownNewCats.add(it.id) }
    }

    renaming?.let { target -> CategoryRenameDialog(viewModel, kind, target.id, target.name, target.listName) { renaming = null } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (firstTabFocusRequester.requestFocusSafely()) break
            }
            delay(180)
            canInteract = true
        }
        val density = LocalDensity.current
        var dialogHeight by remember { mutableStateOf((configuration.screenHeightDp * 0.86f).dp) }
        // Yatay telefonda ya da klavye pencereyi daraltınca sabit bölümler listeye yer bırakmaz
        val isShort = !isTv && dialogHeight < 480.dp
        Surface(
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.86f)
                .onSizeChanged { dialogHeight = with(density) { it.height.toDp() } }
                .onPreviewKeyEvent { event ->
                    !canInteract &&
                        event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_UP &&
                        when (event.nativeKeyEvent.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                            AndroidKeyEvent.KEYCODE_ENTER,
                            AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
                            AndroidKeyEvent.KEYCODE_BUTTON_A -> true
                            else -> false
                        }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isCompact || isShort) 12.dp else 20.dp)
            ) {
                // Başlık ve Kapat Butonu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Kategori yönetimi",
                            color = JawColors.TextPrimary,
                            fontSize = JawText.SectionTitle,
                            fontWeight = FontWeight.Bold
                        )
                        if (!isShort) {
                            Text(
                                text = "Kategorileri gizle, sabitle ya da adını değiştir",
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    JawIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Kapat",
                        onClick = onDismiss
                    )
                }

                Spacer(modifier = Modifier.height(if (isShort) 6.dp else 14.dp))

                // Sekmeler (Canlı, Filmler, Diziler)
                fun Modifier.initialTabFocus(tab: Int): Modifier =
                    if (tab == initialTab) focusRequester(firstTabFocusRequester) else this
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JawChoiceChip(
                        label = "Canlı (${safeLiveCats.size})",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f).initialTabFocus(0)
                    )
                    JawChoiceChip(
                        label = "Filmler (${safeVodCats.size})",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f).initialTabFocus(1)
                    )
                    JawChoiceChip(
                        label = "Diziler (${safeSeriesCats.size})",
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.weight(1f).initialTabFocus(2)
                    )
                }

                Spacer(modifier = Modifier.height(if (isShort) 8.dp else 12.dp))

                // Arama Alanı
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        keyboardOptions = tvKeyboardOptions(),
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Kategori ara…", fontSize = JawText.Secondary, color = JawColors.TextMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = JawColors.TextSecondary) },
                        trailingIcon = {
                            if (!isTv && searchQuery.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .dpadFocusable(
                                            shape = JawShapes.Pill,
                                            focusedBorderColor = JawColors.FocusBorder,
                                            onClick = { searchQuery = "" }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Clear,
                                        contentDescription = "Temizle",
                                        tint = JawColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JawColors.FocusBorder,
                            unfocusedBorderColor = JawColors.Border,
                            focusedTextColor = JawColors.TextPrimary,
                            unfocusedTextColor = JawColors.TextPrimary,
                            focusedContainerColor = JawColors.Surface,
                            unfocusedContainerColor = JawColors.Surface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(searchFocusRequester)
                            .tvOpenKeyboardOnOk()
                            .defaultMinSize(minHeight = 46.dp),
                        shape = JawShapes.Medium
                    )
                    // Kumandayla alanın içindeki düğmeye geçilemez; TV'de yanında durur
                    if (isTv && searchQuery.isNotEmpty()) {
                        JawIconButton(
                            icon = Icons.Default.Clear,
                            contentDescription = "Temizle",
                            onClick = {
                                // Düğme kalkınca odak boşta kalmasın
                                searchFocusRequester.requestFocusSafely()
                                searchQuery = ""
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Toplu Aksiyonlar: yalnız ekranda görünen (aramayla süzülmüş) kategorilere uygulanır
                val isFiltering = searchQuery.isNotBlank()
                val bulkActions: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        JawButton(
                            text = if (!isFiltering) "Tümünü göster" else if (isCompact) "Bulunanı göster" else "Bulunanları göster",
                            variant = JawButtonVariant.SECONDARY,
                            icon = if (isCompact) null else Icons.Default.Visibility,
                            onClick = {
                                viewModel.setAllCategoriesHidden(filteredCategories.map { it.id }, isHidden = false)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        JawButton(
                            text = if (!isFiltering) "Tümünü gizle" else if (isCompact) "Bulunanı gizle" else "Bulunanları gizle",
                            variant = JawButtonVariant.SECONDARY,
                            icon = if (isCompact) null else Icons.Default.VisibilityOff,
                            onClick = {
                                viewModel.setAllCategoriesHidden(filteredCategories.map { it.id }, isHidden = true)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (!isShort) {
                    bulkActions()
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Tek Yüzey İçinde İnce Çizgi Ayırıcılı Kategori Listesi (İç İçe Kart Yok)
                Surface(
                    shape = JawShapes.Medium,
                    color = JawColors.Surface,
                    border = BorderStroke(0.75.dp, JawColors.Border),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (isShort) {
                            item(key = "cat_mgmt_bulk") {
                                Box(modifier = Modifier.padding(12.dp)) { bulkActions() }
                            }
                        }
                        itemsIndexed(
                            filteredCategories,
                            key = { _, item -> "cat_mgmt_${selectedTab}_${item.id}" }
                        ) { idx, category ->
                            val catId = category.id
                            val isHidden = hiddenCats.contains(catId)
                            val isPinned = pinnedCats.contains(catId)

                            CategoryManagementRow(
                                name = category.name,
                                details = listOfNotNull(
                                    "Yeni geldi".takeIf { catId in newCats },
                                    "Listedeki adı: ${category.listName}".takeIf { category.name != category.listName },
                                    "${category.count} içerik".takeIf { category.count > 0 }
                                ).joinToString(" · "),
                                isHidden = isHidden,
                                isPinned = isPinned,
                                showDivider = idx < filteredCategories.lastIndex,
                                isCompact = isCompact,
                                onTogglePin = { viewModel.toggleCategoryPinned(catId) },
                                onRename = { renaming = category },
                                onToggleVisibility = { viewModel.toggleCategoryHidden(catId, !isHidden) }
                            )
                        }
                    }
                }

                // Kısa pencerede üstteki Kapat yeter; değişiklikler zaten anında kaydedilir
                if (!isShort) {
                    Spacer(modifier = Modifier.height(14.dp))

                    JawButton(
                        text = "Kaydet ve kapat",
                        variant = JawButtonVariant.PRIMARY,
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryManagementRow(
    name: String,
    details: String,
    isHidden: Boolean,
    isPinned: Boolean,
    showDivider: Boolean,
    isCompact: Boolean,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onToggleVisibility: () -> Unit
) {
    var toggleFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isHidden) JawColors.Background.copy(alpha = 0.35f) else Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                CategoryRowButton(Icons.Default.PushPin, if (isPinned) "Sabitlemeyi kaldır" else "Sabitle", isActive = isPinned, onClick = onTogglePin)
                CategoryRowButton(Icons.Default.Edit, "Adını değiştir", onClick = onRename)

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        color = if (isHidden) JawColors.TextMuted else JawColors.TextPrimary,
                        fontSize = JawText.Body,
                        fontWeight = if (isPinned) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = if (isCompact) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (details.isNotEmpty()) {
                        Text(
                            text = details,
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = JawShapes.Small,
                color = if (toggleFocused) JawColors.SurfaceElevated else Color.Transparent,
                modifier = Modifier.dpadFocusable(
                    shape = JawShapes.Small,
                    focusedBorderColor = JawColors.FocusBorder,
                    onClick = onToggleVisibility,
                    onFocusStateChange = { toggleFocused = it }
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val stateLabel = if (isHidden) "Gizli" else "Görünür"
                    if (!isCompact) {
                        Text(
                            text = stateLabel,
                            color = if (isHidden) JawColors.TextMuted else JawColors.Success,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Switch(
                        checked = !isHidden,
                        onCheckedChange = null,
                        modifier = Modifier
                            .focusProperties { canFocus = false }
                            .then(if (isCompact) Modifier.semantics { contentDescription = stateLabel } else Modifier),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = JawColors.OnAccent,
                            checkedTrackColor = JawColors.Accent,
                            uncheckedThumbColor = JawColors.TextMuted,
                            uncheckedTrackColor = JawColors.Border
                        )
                    )
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 12.dp),
                color = JawColors.Hairline,
                thickness = 0.5.dp
            )
        }
    }
}

@Composable
private fun CategoryRowButton(icon: ImageVector, description: String, isActive: Boolean = false, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        shape = JawShapes.Small,
        color = when {
            isFocused -> JawColors.Accent.copy(alpha = 0.22f)
            isActive -> JawColors.Accent.copy(alpha = 0.14f)
            else -> JawColors.SurfaceVariant
        },
        modifier = Modifier
            .size(34.dp)
            .dpadFocusable(
                shape = JawShapes.Small,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (isActive || isFocused) JawColors.Accent else JawColors.TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** Yönetim listesindeki satır; [name] ekranda görünen, [listName] sunucudan gelen addır. */
private data class ManagedCategory(val id: String, val name: String, val listName: String, val count: Int)

private const val MAX_CATEGORY_NAME = 60

/** Kategori adını değiştirir; listenin kendisi değişmez, ad yalnız bu cihazda görünür. */
@Composable
internal fun CategoryRenameDialog(
    viewModel: MainViewModel,
    kind: CategoryKind,
    categoryId: String,
    currentName: String,
    listName: String,
    onDismiss: () -> Unit
) {
    GroupNameDialog(
        title = "Kategorinin adını değiştir",
        subtitle = if (currentName != listName) "Listedeki adı: $listName" else null,
        placeholder = "Kategori adı",
        initialName = currentName,
        maxLength = MAX_CATEGORY_NAME,
        confirmLabel = "Kaydet",
        onConfirm = { typed ->
            val name = typed.trim().replace(Regex("\\s+"), " ")
            viewModel.renameCategory(kind, categoryId, name.takeIf { it != listName.trim() })
            onDismiss()
        },
        resetLabel = if (currentName != listName) "Listedeki adı kullan" else null,
        onReset = {
            viewModel.renameCategory(kind, categoryId, null)
            onDismiss()
        },
        onDismiss = onDismiss
    )
}
