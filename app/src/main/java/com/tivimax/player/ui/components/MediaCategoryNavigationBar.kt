package com.tivimax.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer

/**
 * Modern ve akıcı dikey konum kategori yatay gezinme çubuğu (Chips Row).
 * - "Tümü" seçeneği ve kategori çiplerini yatay kaydırılabilir olarak sunar.
 * - Seçili kategoriyi otomatik görünür alana kaydırır.
 * - Sonda bulunan "Kategoriler ▾" butonuyla arama destekli tam liste BottomSheet açar.
 */
@Composable
fun MediaCategoryNavigationBar(
    categories: List<CategoryUiItem>,
    selectedCategoryId: String,
    onCategorySelected: (String) -> Unit,
    totalCount: Int,
    allLabel: String = "Tümü",
    defaultIcon: ImageVector = Icons.Default.Movie,
    onOpenAllCategories: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCategories = remember(categories) {
        categories
            .filter { it.id != "all" }
            .distinctBy { it.id }
    }
    val listState = rememberLazyListState()

    LaunchedEffect(selectedCategoryId) {
        if (selectedCategoryId == "all" || selectedCategoryId.isEmpty()) {
            listState.animateScrollToItem(0)
        } else {
            val index = safeCategories.indexOfFirst { it.id == selectedCategoryId }
            if (index >= 0) {
                listState.animateScrollToItem(index + 1)
            }
        }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        // 1. "Tümü" Çipi
        item(key = "media_cat_all") {
            val isSelected = selectedCategoryId == "all" || selectedCategoryId.isEmpty()
            MediaChipItem(
                title = allLabel,
                count = totalCount,
                isSelected = isSelected,
                leadingIcon = defaultIcon,
                onClick = { onCategorySelected("all") }
            )
        }

        // 2. Kategori Çipleri
        itemsIndexed(safeCategories, key = { idx, it -> "media_cat_${it.id}_$idx" }) { _, cat ->
            val isSelected = cat.id == selectedCategoryId
            MediaChipItem(
                title = cat.name,
                count = cat.count,
                isSelected = isSelected,
                leadingIcon = cat.icon,
                onClick = { onCategorySelected(cat.id) }
            )
        }

        // 3. "Kategoriler ▾" Butonu
        item(key = "media_cat_more_btn") {
            Surface(
                shape = JawShapes.Pill,
                color = JawColors.Accent.copy(alpha = 0.14f),
                modifier = Modifier.dpadFocusable(
                    shape = JawShapes.Pill,
                    focusedBorderColor = JawColors.FocusBorder,
                    onClick = onOpenAllCategories
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = "Tüm kategoriler",
                        tint = JawColors.Accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Kategoriler",
                        color = JawColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Kompakt Başlık Seçici Barı (DROPDOWN Modu İçin).
 * Ekranın üstünde tek satırlık zarif bir kart olarak seçili kategoriyi ve içerik sayısını gösterir.
 */
@Composable
fun MediaCategoryDropdownBar(
    selectedCategoryName: String,
    selectedCategoryCount: Int,
    onOpenCategorySheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = JawShapes.Medium,
        color = JawColors.SurfaceElevated,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onOpenCategorySheet
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(JawColors.Accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column {
                    Text(
                        text = "Kategori",
                        color = JawColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal
                    )
                    Text(
                        text = selectedCategoryName,
                        color = JawColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (selectedCategoryCount > 0) {
                    Surface(
                        shape = JawShapes.Pill,
                        color = JawColors.SurfaceVariant
                    ) {
                        Text(
                            text = "$selectedCategoryCount",
                            color = JawColors.Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Kategoriyi değiştir",
                    tint = JawColors.Accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Tekil Kategori Çipi (Chip Item).
 */
@Composable
private fun MediaChipItem(
    title: String,
    count: Int,
    isSelected: Boolean,
    leadingIcon: ImageVector,
    onClick: () -> Unit
) {
    val bgColor = if (isSelected) JawColors.Accent else JawColors.SurfaceElevated
    val textColor = if (isSelected) JawColors.OnAccent else JawColors.TextPrimary
    val iconColor = if (isSelected) JawColors.OnAccent else JawColors.Accent

    Surface(
        shape = JawShapes.Pill,
        color = bgColor,
        modifier = Modifier.dpadFocusable(
            shape = JawShapes.Pill,
            focusedBorderColor = JawColors.FocusBorder,
            isAccentFilled = isSelected,
            onClick = onClick
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = title,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (count > 0) {
                val badgeBg = if (isSelected) JawColors.OnAccent.copy(alpha = 0.16f) else JawColors.SurfaceVariant
                val badgeText = if (isSelected) JawColors.OnAccent else JawColors.TextSecondary
                Box(
                    modifier = Modifier
                        .clip(JawShapes.Pill)
                        .background(badgeBg)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "$count",
                        color = badgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Arama Destekli Kategori Seçici Bottom Sheet.
 * Çok sayıda kategori arasında anında filtreleme ve 1 dokunuşla seçim imkanı sunar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCategoryBottomSheet(
    title: String = "Kategoriler",
    /** En üstte duran hazır gruplar (son izlenenler gibi). */
    groups: List<CategoryUiItem> = emptyList(),
    categories: List<CategoryUiItem>,
    selectedCategoryId: String,
    totalCount: Int,
    onCategorySelected: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val safeCategories = remember(categories) {
        categories
            .filter { it.id != "all" }
            .distinctBy { it.id }
    }
    var searchQuery by remember { mutableStateOf("") }

    val filteredCategories = remember(safeCategories, searchQuery) {
        if (searchQuery.isBlank()) {
            safeCategories
        } else {
            safeCategories.filter {
                TurkishStringNormalizer.matches(it.name, searchQuery)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        containerColor = JawColors.Background,
        dragHandle = { BottomSheetDefaults.DragHandle(color = JawColors.Border) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            // Başlık
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = title,
                        color = JawColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${safeCategories.size} kategori",
                    color = JawColors.TextSecondary,
                    fontSize = 12.sp
                )
            }

            // Arama Kutusu
            OutlinedTextField(
                keyboardOptions = tvKeyboardOptions(),
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Kategori ara…", color = JawColors.TextSecondary, fontSize = 13.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Ara",
                        tint = JawColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                },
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
                                imageVector = Icons.Default.Close,
                                contentDescription = "Temizle",
                                tint = JawColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = JawShapes.Medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JawColors.Accent,
                    unfocusedBorderColor = JawColors.Border,
                    focusedContainerColor = JawColors.Card,
                    unfocusedContainerColor = JawColors.Card,
                    focusedTextColor = JawColors.TextPrimary,
                    unfocusedTextColor = JawColors.TextPrimary
                ),
                modifier = Modifier
                    .tvOpenKeyboardOnOk()
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Kategori Listesi
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // "Tüm İçerikler" Seçeneği
                if (searchQuery.isBlank()) {
                    items(groups, key = { "bottom_sheet_group_${it.id}" }) { group ->
                        CategorySheetItem(
                            name = group.name,
                            count = group.count,
                            icon = group.icon,
                            isSelected = group.id == selectedCategoryId,
                            onClick = {
                                onCategorySelected(group.id)
                                onDismissRequest()
                            }
                        )
                    }
                    item(key = "bottom_sheet_cat_all") {
                        val isSelected = selectedCategoryId == "all" || selectedCategoryId.isEmpty()
                        CategorySheetItem(
                            name = "Tüm içerikler",
                            count = totalCount,
                            icon = Icons.Default.GridView,
                            isSelected = isSelected,
                            onClick = {
                                onCategorySelected("all")
                                onDismissRequest()
                            }
                        )
                    }
                }

                itemsIndexed(filteredCategories, key = { idx, it -> "bottom_sheet_${it.id}_$idx" }) { _, cat ->
                    val isSelected = cat.id == selectedCategoryId
                    CategorySheetItem(
                        name = cat.name,
                        count = cat.count,
                        icon = cat.icon,
                        isSelected = isSelected,
                        onClick = {
                            onCategorySelected(cat.id)
                            onDismissRequest()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategorySheetItem(
    name: String,
    count: Int,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = JawShapes.Medium,
        color = if (isSelected) JawColors.Accent.copy(alpha = 0.14f) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) JawColors.Accent else JawColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = name,
                    color = if (isSelected) JawColors.Accent else JawColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (count > 0) {
                    Text(
                        text = "$count içerik",
                        color = JawColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Seçili",
                        tint = JawColors.Accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Dikey Kategori Navigasyon Modunu Değiştiren Hızlı Geçiş Butonu (Toggle).
 * Kullanıcının Yatay Çipler, Sol Panel veya Açılır Menü arasında tek tıkla geçiş yapmasını sağlar.
 */
@Composable
fun CategoryNavStyleToggleButton(
    currentStyle: String,
    onStyleChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    val (label, icon) = when (currentStyle) {
        UserPreferences.PORTRAIT_CAT_NAV_SIDEBAR -> Pair("Sol panel", Icons.AutoMirrored.Filled.ViewSidebar)
        UserPreferences.PORTRAIT_CAT_NAV_DROPDOWN -> Pair("Açılır menü", Icons.Default.ExpandCircleDown)
        else -> Pair("Çipler", Icons.AutoMirrored.Filled.ViewList)
    }

    Box(modifier = modifier) {
        ActionChipButton(
            text = label,
            icon = icon,
            onClick = { expanded = true }
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(JawColors.Surface)
        ) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "Üstte kaydırmalı",
                            color = if (currentStyle == UserPreferences.PORTRAIT_CAT_NAV_CHIPS) JawColors.Accent else JawColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Geniş afiş ızgarası ve üstte kategori çipleri",
                            color = JawColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ViewList,
                        contentDescription = null,
                        tint = if (currentStyle == UserPreferences.PORTRAIT_CAT_NAV_CHIPS) JawColors.Accent else JawColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onStyleChange(UserPreferences.PORTRAIT_CAT_NAV_CHIPS)
                    expanded = false
                }
            )

            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "Sol panel",
                            color = if (currentStyle == UserPreferences.PORTRAIT_CAT_NAV_SIDEBAR) JawColors.Accent else JawColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Solda sabit kategori sütunu ve sağda içerikler",
                            color = JawColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ViewSidebar,
                        contentDescription = null,
                        tint = if (currentStyle == UserPreferences.PORTRAIT_CAT_NAV_SIDEBAR) JawColors.Accent else JawColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onStyleChange(UserPreferences.PORTRAIT_CAT_NAV_SIDEBAR)
                    expanded = false
                }
            )

            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "Açılır menü",
                            color = if (currentStyle == UserPreferences.PORTRAIT_CAT_NAV_DROPDOWN) JawColors.Accent else JawColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tek satırlık kategori seçici ve maksimum alan",
                            color = JawColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.ExpandCircleDown,
                        contentDescription = null,
                        tint = if (currentStyle == UserPreferences.PORTRAIT_CAT_NAV_DROPDOWN) JawColors.Accent else JawColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onStyleChange(UserPreferences.PORTRAIT_CAT_NAV_DROPDOWN)
                    expanded = false
                }
            )
        }
    }
}
