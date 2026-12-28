package com.tivimax.player.ui.live.modern

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.LiveCategory
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/**
 * Sade yatay kategori filtre sekmeleri:
 * Seçili sekmede yumuşak tonal vurgu dolgusu, pasif sekmelerde sakin hap yüzey (ağır parlak çerçeveler yok).
 */
@Composable
fun CategoryChipsRow(
    categories: List<LiveCategory>,
    selectedCategory: String,
    totalChannelsCount: Int,
    favoriteChannelsCount: Int,
    onCategorySelected: (String) -> Unit,
    onOpenAllCategories: () -> Unit,
    modifier: Modifier = Modifier,
    // G-081: Gruplarım (Favoriler'in hemen ardından gösterilir)
    groupCategories: List<LiveCategory> = emptyList(),
    onOpenGroups: (() -> Unit)? = null,
    recentChannelsCount: Int = 0
) {
    val listState = rememberLazyListState()
    val contentCategories = remember(categories) {
        categories
            .filter { it.categoryId != "all" && it.categoryId != "favorites" && it.categoryId != "recents" }
            .distinctBy { it.categoryId }
    }

    LaunchedEffect(selectedCategory, contentCategories) {
        // Önce Son izlenenler, Tümü ve Favoriler durur
        if (selectedCategory == "all" || selectedCategory == "recents") {
            listState.animateScrollToItem(0)
        } else if (selectedCategory == "favorites") {
            listState.animateScrollToItem(1)
        } else {
            val groupIndex = groupCategories.indexOfFirst { it.categoryId == selectedCategory }
            val index = contentCategories.indexOfFirst { it.categoryId == selectedCategory }
            val groupOffset = groupCategories.size + (if (onOpenGroups != null) 1 else 0)
            if (groupIndex >= 0) {
                listState.animateScrollToItem(groupIndex + 3)
            } else if (index >= 0) {
                listState.animateScrollToItem((index + 3 + groupOffset).coerceAtLeast(0))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(JawColors.Background.copy(alpha = 0.94f))
    ) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            item(key = "cat_recents") {
                val isSelected = selectedCategory == "recents"
                CategoryChipItem(
                    title = "Son izlenenler",
                    count = recentChannelsCount,
                    isSelected = isSelected,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = if (isSelected) JawColors.Accent else JawColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    onClick = { onCategorySelected("recents") }
                )
            }

            item(key = "cat_all") {
                CategoryChipItem(
                    title = "Tümü",
                    count = totalChannelsCount,
                    isSelected = selectedCategory == "all",
                    leadingIcon = null,
                    onClick = { onCategorySelected("all") }
                )
            }

            item(key = "cat_favorites") {
                val isSelected = selectedCategory == "favorites"
                CategoryChipItem(
                    title = "Favoriler",
                    count = favoriteChannelsCount,
                    isSelected = isSelected,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = if (isSelected) JawColors.Accent else JawColors.Gold,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    onClick = { onCategorySelected("favorites") }
                )
            }

            // G-081: Gruplarım
            itemsIndexed(
                items = groupCategories,
                key = { _, group -> "chip_grp_${group.categoryId}" }
            ) { _, group ->
                val isSelected = selectedCategory == group.categoryId
                CategoryChipItem(
                    title = group.categoryName,
                    count = group.itemCount,
                    isSelected = isSelected,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = if (isSelected) JawColors.Accent else JawColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    onClick = { onCategorySelected(group.categoryId) }
                )
            }
            if (onOpenGroups != null) {
                item(key = "chip_groups_manage") {
                    CategoryChipItem(
                        title = "Gruplarım",
                        count = 0,
                        isSelected = false,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.FolderSpecial,
                                contentDescription = null,
                                tint = JawColors.Accent,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        onClick = onOpenGroups
                    )
                }
            }

            itemsIndexed(
                items = contentCategories,
                key = { index, cat -> "chip_${cat.categoryId}_$index" }
            ) { _, category ->
                CategoryChipItem(
                    title = category.categoryName,
                    count = category.itemCount,
                    isSelected = selectedCategory == category.categoryId,
                    leadingIcon = null,
                    onClick = { onCategorySelected(category.categoryId) }
                )
            }

            item(key = "btn_all_categories") {
                var isFocused by remember { mutableStateOf(false) }
                Surface(
                    shape = JawShapes.Pill,
                    color = if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated.copy(alpha = 0.72f),
                    modifier = Modifier
                        .height(34.dp)
                        .dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Pill,
                            onClick = onOpenAllCategories,
                            onFocusStateChange = { isFocused = it }
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Kategoriler",
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Tüm kategorileri gör",
                            tint = JawColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = JawColors.Hairline
        )
    }
}

@Composable
private fun CategoryChipItem(
    title: String,
    count: Int,
    isSelected: Boolean,
    leadingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    val backgroundColor by animateColorAsState(
        targetValue = when {
            isSelected -> JawColors.Accent.copy(alpha = 0.18f)
            isFocused -> JawColors.SurfaceVariant
            else -> JawColors.SurfaceElevated.copy(alpha = 0.72f)
        },
        animationSpec = tween(160),
        label = "chip_bg"
    )

    val contentColor by animateColorAsState(
        targetValue = when {
            isSelected -> JawColors.Accent
            isFocused -> JawColors.TextPrimary
            else -> JawColors.TextSecondary
        },
        animationSpec = tween(160),
        label = "chip_fg"
    )

    Surface(
        shape = JawShapes.Pill,
        color = backgroundColor,
        modifier = Modifier
            .height(34.dp)
            .wrapContentWidth()
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Pill,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            leadingIcon?.invoke()

            Text(
                text = title,
                color = contentColor,
                fontSize = JawText.Secondary,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp)
            )

            if (count > 0) {
                Text(
                    text = if (count > 999) "${count / 1000}k" else count.toString(),
                    color = if (isSelected) JawColors.Accent.copy(alpha = 0.8f) else JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
