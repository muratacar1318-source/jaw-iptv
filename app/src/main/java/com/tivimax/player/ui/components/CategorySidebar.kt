package com.tivimax.player.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.ui.tv.JawSearchField
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class CategoryUiItem(
    val id: String,
    val name: String,
    val count: Int,
    val icon: ImageVector = Icons.Default.Folder,
    val iconTint: Color = JawColors.Accent
)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun CategorySidebar(
    categories: List<CategoryUiItem>,
    selectedCategoryId: String,
    onCategorySelected: (String) -> Unit,
    title: String = "Kategoriler",
    totalCount: Int = 0,
    allLabel: String = "Tümü",
    onFilterClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    // G-045: TV'de kategori seçilince odak içeriğe geçer; sola dönünce seçili kategoriye gelir
    tvFocusBehavior: Boolean = false,
    // G-052: Listenin en sonuna eklenen isteğe bağlı satır (ör. TV'de "+18 kilitli")
    footer: (@Composable () -> Unit)? = null,
    /** En üstte duran hazır gruplar (son izlenenler gibi). */
    groups: List<CategoryUiItem> = emptyList()
) {
    val safeCategories = remember(categories) {
        categories
            .filter { it.id != "all" }
            .distinctBy { it.id }
    }
    val effectiveTotalCount = remember(categories, totalCount, safeCategories) {
        if (totalCount > 0) totalCount
        else categories.firstOrNull { it.id == "all" }?.count ?: safeCategories.sumOf { it.count }
    }

    // G-045: TV odak davranışı — tek güvenli sağa geçiş; kullanıcı yan menüde yön tuşuna basarsa anında iptal
    val focusManager = LocalFocusManager.current
    val focusScope = rememberCoroutineScope()
    var listHasFocus by remember { mutableStateOf(false) }
    val selectedRequester = remember { FocusRequester() }
    var selectedItemAttached by remember { mutableStateOf(false) }
    var pendingFocusMoveJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pendingFocusMoveJob?.cancel()
            pendingFocusMoveJob = null
        }
    }

    val selectCategory: (String) -> Unit = { id ->
        pendingFocusMoveJob?.cancel()
        onCategorySelected(id)
        if (tvFocusBehavior) {
            pendingFocusMoveJob = focusScope.launch {
                withFrameNanos { }
                delay(120)
                if (listHasFocus) {
                    focusManager.moveFocus(FocusDirection.Right)
                }
            }
        }
    }

    var categorySearchQuery by remember { mutableStateOf("") }
    val filteredSidebarCategories = remember(safeCategories, categorySearchQuery) {
        val q = categorySearchQuery.trim()
        if (q.isEmpty()) safeCategories
        else safeCategories.filter { TurkishStringNormalizer.matches(it.name, q) }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(min = 120.dp, max = 250.dp)
            .fillMaxWidth(0.26f)
            .clip(JawShapes.Large)
            .background(JawColors.Surface.copy(alpha = 0.78f))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        // Üst Başlık: "Kategoriler" / "Türler" + Filtre İkonu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = JawColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (onFilterClick != null) {
                var filterFocused by remember { mutableStateOf(false) }
                Surface(
                    shape = JawShapes.Small,
                    color = if (filterFocused) JawColors.Accent.copy(alpha = 0.22f) else JawColors.SurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .size(30.dp)
                        .dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Small,
                            onClick = onFilterClick,
                            onFocusStateChange = { filterFocused = it }
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Kategorileri yönet",
                            tint = JawColors.Accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        JawSearchField(
            value = categorySearchQuery,
            onValueChange = { categorySearchQuery = it },
            placeholder = "Kategori ara…"
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    val code = event.nativeKeyEvent.keyCode
                    if (code == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                        code == AndroidKeyEvent.KEYCODE_DPAD_UP ||
                        code == AndroidKeyEvent.KEYCODE_DPAD_DOWN ||
                        code == AndroidKeyEvent.KEYCODE_BACK
                    ) {
                        pendingFocusMoveJob?.cancel()
                        pendingFocusMoveJob = null
                    }
                    false
                }
                .onFocusChanged {
                    listHasFocus = it.hasFocus
                    if (!it.hasFocus) {
                        pendingFocusMoveJob?.cancel()
                        pendingFocusMoveJob = null
                    }
                }
                .then(
                    if (tvFocusBehavior) {
                        Modifier.focusProperties {
                            onEnter = {
                                if (selectedItemAttached) {
                                    selectedRequester.requestFocusSafely()
                                }
                            }
                        }
                    } else {
                        Modifier.focusRestorer()
                    }
                ),
            contentPadding = PaddingValues(bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (categorySearchQuery.isBlank()) {
                items(groups, key = { "sidebar_group_${it.id}" }) { group ->
                    val isSelected = group.id == selectedCategoryId
                    SelectedCategoryAnchor(
                        isSelected = isSelected,
                        requester = selectedRequester,
                        onAttachedChange = { selectedItemAttached = it }
                    ) {
                        SidebarCategoryRow(
                            name = group.name,
                            count = group.count,
                            icon = group.icon,
                            iconTint = group.iconTint,
                            isSelected = isSelected,
                            onClick = { selectCategory(group.id) }
                        )
                    }
                }
                item(key = "sidebar_cat_all") {
                    val isSelected = selectedCategoryId == "all" || selectedCategoryId.isEmpty()
                    SelectedCategoryAnchor(
                        isSelected = isSelected,
                        requester = selectedRequester,
                        onAttachedChange = { selectedItemAttached = it }
                    ) {
                        SidebarCategoryRow(
                            name = allLabel,
                            count = effectiveTotalCount,
                            icon = Icons.Default.Folder,
                            iconTint = JawColors.Accent,
                            isSelected = isSelected,
                            onClick = { selectCategory("all") }
                        )
                    }
                }
            }

            itemsIndexed(filteredSidebarCategories, key = { idx, it -> "sidebar_cat_${it.id}_$idx" }) { _, cat ->
                val isSelected = cat.id == selectedCategoryId
                SelectedCategoryAnchor(
                    isSelected = isSelected,
                    requester = selectedRequester,
                    onAttachedChange = { selectedItemAttached = it }
                ) {
                    SidebarCategoryRow(
                        name = cat.name,
                        count = cat.count,
                        icon = cat.icon,
                        iconTint = cat.iconTint,
                        isSelected = isSelected,
                        onClick = { selectCategory(cat.id) }
                    )
                }
            }

            if (footer != null) {
                item(key = "sidebar_footer") {
                    Spacer(modifier = Modifier.height(6.dp))
                    footer()
                }
            }
        }
    }
}

/**
 * çerçevesiz tonal kategori satırı:
 * - Seçili satırda ince tonal vurgu + sol kenarda 3.dp vurgu çubuğu
 * - Odaklanmamış satırlarda ağır çerçeve yok
 */
@Composable
private fun SidebarCategoryRow(
    name: String,
    count: Int,
    icon: ImageVector,
    iconTint: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    val rowBg = when {
        isSelected && isFocused -> JawColors.Accent.copy(alpha = 0.22f)
        isSelected -> JawColors.Accent.copy(alpha = 0.14f)
        isFocused -> JawColors.SurfaceVariant.copy(alpha = 0.85f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(JawShapes.Small)
            .background(rowBg)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Small,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(JawColors.Accent)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                isSelected || isFocused -> JawColors.Accent
                else -> iconTint.copy(alpha = 0.65f)
            },
            modifier = Modifier.size(16.dp)
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = name,
            color = if (isSelected || isFocused) JawColors.TextPrimary else JawColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (count > 0) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "$count",
                color = if (isSelected) JawColors.Accent else JawColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

/**
 * G-045: Seçili kategoriye odak bağlantısı. Yapı her durumda aynı kalır (sadece modifier değişir),
 * böylece seçim değişince öğe yeniden oluşturulmaz ve odak kaybolmaz.
 */
@Composable
private fun SelectedCategoryAnchor(
    isSelected: Boolean,
    requester: FocusRequester,
    onAttachedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    DisposableEffect(isSelected) {
        if (isSelected) onAttachedChange(true)
        onDispose {
            if (isSelected) onAttachedChange(false)
        }
    }
    Box(modifier = if (isSelected) Modifier.focusRequester(requester) else Modifier) {
        content()
    }
}
