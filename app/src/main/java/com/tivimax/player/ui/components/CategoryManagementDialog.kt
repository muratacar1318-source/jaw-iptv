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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tivimax.player.ui.AdultFilter
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.design.*
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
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

    val currentRawCategories = remember(selectedTab, safeLiveCats, safeVodCats, safeSeriesCats) {
        when (selectedTab) {
            0 -> safeLiveCats.map { Triple(it.categoryId, it.categoryName, it.itemCount) }
            1 -> safeVodCats.map { Triple(it.categoryId, it.categoryName, it.itemCount) }
            else -> safeSeriesCats.map { Triple(it.categoryId, it.categoryName, it.itemCount) }
        }
    }

    val filteredCategories = remember(currentRawCategories, searchQuery, pinnedCats) {
        currentRawCategories
            .filter { searchQuery.isBlank() || TurkishStringNormalizer.matches(it.second, searchQuery) }
            .distinctBy { it.first }
            .sortedWith(
                compareByDescending<Triple<String, String, Int>> { pinnedCats.contains(it.first) }
            )
    }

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
        Surface(
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.86f)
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
                    .padding(20.dp)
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
                        Text(
                            text = "Kategorileri gizle veya en üste sabitle",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    JawIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Kapat",
                        onClick = onDismiss
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Sekmeler (Canlı, Filmler, Diziler)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JawChoiceChip(
                        label = "Canlı (${safeLiveCats.size})",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(firstTabFocusRequester)
                    )
                    JawChoiceChip(
                        label = "Filmler (${safeVodCats.size})",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f)
                    )
                    JawChoiceChip(
                        label = "Diziler (${safeSeriesCats.size})",
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Arama Alanı
                OutlinedTextField(
                    keyboardOptions = tvKeyboardOptions(),
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Kategori ara…", fontSize = JawText.Secondary, color = JawColors.TextMuted) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = JawColors.TextSecondary) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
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
                        .tvOpenKeyboardOnOk()
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp),
                    shape = JawShapes.Medium
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Toplu Aksiyonlar: yalnız ekranda görünen (aramayla süzülmüş) kategorilere uygulanır
                val isFiltering = searchQuery.isNotBlank()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JawButton(
                        text = if (isFiltering) "Bulunanları göster" else "Tümünü göster",
                        variant = JawButtonVariant.SECONDARY,
                        icon = Icons.Default.Visibility,
                        onClick = {
                            viewModel.setAllCategoriesHidden(filteredCategories.map { it.first }, isHidden = false)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    JawButton(
                        text = if (isFiltering) "Bulunanları gizle" else "Tümünü gizle",
                        variant = JawButtonVariant.SECONDARY,
                        icon = Icons.Default.VisibilityOff,
                        onClick = {
                            viewModel.setAllCategoriesHidden(filteredCategories.map { it.first }, isHidden = true)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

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
                        itemsIndexed(
                            filteredCategories,
                            key = { _, item -> "cat_mgmt_${selectedTab}_${item.first}" }
                        ) { idx, (catId, catName, count) ->
                            val isHidden = hiddenCats.contains(catId)
                            val isPinned = pinnedCats.contains(catId)

                            CategoryManagementRow(
                                name = catName,
                                count = count,
                                isHidden = isHidden,
                                isPinned = isPinned,
                                showDivider = idx < filteredCategories.lastIndex,
                                onTogglePin = { viewModel.toggleCategoryPinned(catId) },
                                onToggleVisibility = { viewModel.toggleCategoryHidden(catId, !isHidden) }
                            )
                        }
                    }
                }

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

@Composable
private fun CategoryManagementRow(
    name: String,
    count: Int,
    isHidden: Boolean,
    isPinned: Boolean,
    showDivider: Boolean,
    onTogglePin: () -> Unit,
    onToggleVisibility: () -> Unit
) {
    var pinFocused by remember { mutableStateOf(false) }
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
                Surface(
                    shape = JawShapes.Small,
                    color = when {
                        pinFocused -> JawColors.Accent.copy(alpha = 0.22f)
                        isPinned -> JawColors.Accent.copy(alpha = 0.14f)
                        else -> JawColors.SurfaceVariant
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .dpadFocusable(
                            shape = JawShapes.Small,
                            focusedBorderColor = JawColors.FocusBorder,
                            onClick = onTogglePin,
                            onFocusStateChange = { pinFocused = it }
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = "Sabitle",
                            tint = if (isPinned || pinFocused) JawColors.Accent else JawColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        color = if (isHidden) JawColors.TextMuted else JawColors.TextPrimary,
                        fontSize = JawText.Body,
                        fontWeight = if (isPinned) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (count > 0) {
                        Text(
                            text = "$count içerik",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption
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
                    Text(
                        text = if (isHidden) "Gizli" else "Görünür",
                        color = if (isHidden) JawColors.TextMuted else JawColors.Success,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Switch(
                        checked = !isHidden,
                        onCheckedChange = null,
                        modifier = Modifier.focusProperties { canFocus = false },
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
