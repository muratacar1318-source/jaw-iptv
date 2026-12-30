package com.tivimax.player.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawChoiceChip
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawEmptyState
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawSwitchRow
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.isWideLayout
import com.tivimax.player.ui.design.jawPanel
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Ekranın, süzgeç düğmesini çizen her bölüme verdiği bilgi. */
internal class CatalogFilterControl(
    val filter: CatalogFilter,
    val onOpen: () -> Unit,
    val onClear: () -> Unit,
    /** Ekranda aynı anda tek süzgeç düğmesi vardır; TV'de süzgeç değişince odak ona verilir. */
    val buttonFocus: FocusRequester,
    private val hasSource: Boolean
) {
    /** Liste boş değil ama süzgeç hepsini gizliyor; sonuç boşken sorulur. */
    val isHidingAll: Boolean get() = filter.isActive && hasSource
    val label: String get() = if (filter.isActive) "Süzgeç (${filter.activeCount})" else "Süzgeç"
}

/** Son süzme sonucu: detaydan dönünce liste yeniden süzülene dek boş görünmesin. Ekran bırakılınca silinir. */
internal class CatalogFilterMemory<T> {
    class Result<T>(val source: List<T>, val filter: CatalogFilter, val seenIds: Set<Int>, val items: List<T>) {
        fun isFor(source: List<T>, filter: CatalogFilter, seenIds: Set<Int>): Boolean =
            this.source == source && this.filter == filter && this.seenIds == seenIds
    }

    var last: Result<T>? = null
}

/** [isReady] false iken [items] bir önceki listenin sonucudur ya da boştur. */
internal class FilteredCatalog<T>(val items: List<T>, val isReady: Boolean)

/** Listeyi arka planda süzer; süzgeç kapalıysa liste aynen döner. */
@Composable
internal fun <T> rememberFilteredCatalog(
    source: List<T>,
    filter: CatalogFilter,
    seenIds: Set<Int>,
    memory: CatalogFilterMemory<T>,
    newReader: () -> CatalogReader<T>
): FilteredCatalog<T> {
    if (!filter.isActive) return FilteredCatalog(source, isReady = true)
    var result by remember { mutableStateOf(memory.last?.takeIf { it.isFor(source, filter, seenIds) }) }
    LaunchedEffect(source, filter, seenIds) {
        if (result?.isFor(source, filter, seenIds) == true) return@LaunchedEffect
        val items = withContext(Dispatchers.Default) {
            val reader = newReader()
            source.filter { filter.matches(it, reader, seenIds) }
        }
        val fresh = CatalogFilterMemory.Result(source, filter, seenIds, items)
        memory.last = fresh
        result = fresh
    }
    val current = result
    return FilteredCatalog(current?.items.orEmpty(), current?.isFor(source, filter, seenIds) == true)
}

/** Süzgece uyan içerik yokken gösterilir. */
@Composable
internal fun CatalogFilterEmptyState(isSeries: Boolean, onClear: () -> Unit) {
    JawEmptyState(
        icon = Icons.Default.FilterAlt,
        title = if (isSeries) "Süzgece uyan dizi yok" else "Süzgece uyan film yok",
        message = "Seçimlerini azaltmayı ya da başka bir kategoriyi dene.",
        actionLabel = "Süzgeci temizle",
        onAction = onClear
    )
}

/** Telefonun dar üst çubuğundaki düğme; etkin süzgeç sayısı simgenin köşesinde yazar. */
@Composable
internal fun CatalogFilterIconButton(control: CatalogFilterControl) {
    val count = control.filter.activeCount
    Box(
        modifier = Modifier
            .size(JawSizes.IconButton)
            .dpadFocusable(
                shape = CircleShape,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = control.onOpen
            )
            .semantics { contentDescription = if (count > 0) "Süzgeç, $count etkin" else "Süzgeç" },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.FilterAlt,
            contentDescription = null,
            tint = if (count > 0) JawColors.Accent else JawColors.TextSecondary,
            modifier = Modifier.size(21.dp)
        )
        if (count > 0) {
            Text(
                text = count.toString(),
                color = JawColors.Accent,
                fontSize = JawText.Caption,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center).offset(x = 14.dp, y = (-9).dp)
            )
        }
    }
}

/**
 * Süzgeç penceresi: telefonda alt sayfa, TV ve tablette ortada pencere. Seçimler "Uygula"ya basınca geçerli olur;
 * Geri tuşu değişiklikleri bırakır. [source] süzülmemiş listedir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> CatalogFilterDialog(
    source: List<T>,
    filter: CatalogFilter,
    seenIds: Set<Int>,
    isSeries: Boolean,
    newReader: () -> CatalogReader<T>,
    onApply: (CatalogFilter) -> Unit,
    onDismiss: () -> Unit
) {
    if (isWideLayout()) {
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .jawPanel(JawShapes.Large)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FilterForm(source, filter, seenIds, isSeries, newReader, onApply)
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = JawColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = JawColors.TextMuted) },
            shape = JawShapes.Large.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = JawSizes.ScreenEdge, end = JawSizes.ScreenEdge, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FilterForm(source, filter, seenIds, isSeries, newReader, onApply)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ColumnScope.FilterForm(
    source: List<T>,
    filter: CatalogFilter,
    seenIds: Set<Int>,
    isSeries: Boolean,
    newReader: () -> CatalogReader<T>,
    onApply: (CatalogFilter) -> Unit
) {
    val isTv = LocalIsTvDevice.current
    var draft by remember { mutableStateOf(filter) }
    val firstFocus = remember { FocusRequester() }

    val options by produceState<CatalogFilterOptions?>(null, source) {
        val found = withContext(Dispatchers.Default) { CatalogFilterOptions.of(source, newReader()) }
        // Başka kategoride seçilmiş değer bu listede olmasa da görünür kalır; yoksa kaldırılamazdı
        value = found.copy(
            years = (found.years + filter.years).distinct().sortedWith(compareByDescending<YearSpan> { it.to }.thenByDescending { it.from }),
            ratings = (found.ratings + filter.minRating).filter { it > 0 }.distinct().sorted(),
            genres = (found.genres + filter.genres).distinct()
        )
    }
    val matchCount by produceState<Int?>(null, source, draft, seenIds) {
        delay(120)
        value = withContext(Dispatchers.Default) {
            val reader = newReader()
            source.count { draft.matches(it, reader, seenIds) }
        }
    }

    LaunchedEffect(options != null) {
        if (!isTv || options == null) return@LaunchedEffect
        repeat(10) {
            withFrameNanos { }
            if (firstFocus.requestFocusSafely()) return@LaunchedEffect
            delay(40)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "Süzgeç",
            color = JawColors.TextPrimary,
            fontSize = JawText.SectionTitle,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = when (val count = matchCount) {
                null -> "Sayılıyor…"
                0 -> if (isSeries) "Uyan dizi yok" else "Uyan film yok"
                else -> if (isSeries) "$count dizi uyuyor" else "$count film uyuyor"
            },
            color = JawColors.TextSecondary,
            fontSize = JawText.Secondary
        )
    }

    val current = options
    if (current == null) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
        }
    } else {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // İlk odak, listede hangi başlık varsa onun ilk seçeneğine gider
            val firstSection = when {
                current.genres.isNotEmpty() -> "genre"
                current.years.isNotEmpty() -> "year"
                current.ratings.isNotEmpty() -> "rating"
                else -> "seen"
            }
            fun focusFor(section: String, index: Int): Modifier =
                if (section == firstSection && index == 0) Modifier.focusRequester(firstFocus) else Modifier

            if (current.genres.isNotEmpty()) {
                FilterSection("Tür") {
                    current.genres.forEachIndexed { index, genre ->
                        JawChoiceChip(
                            label = genre,
                            selected = genre in draft.genres,
                            onClick = { draft = draft.copy(genres = draft.genres.toggled(genre)) },
                            modifier = focusFor("genre", index)
                        )
                    }
                }
            }
            if (current.years.isNotEmpty()) {
                FilterSection("Yıl") {
                    current.years.forEachIndexed { index, span ->
                        JawChoiceChip(
                            label = span.label,
                            selected = span in draft.years,
                            onClick = { draft = draft.copy(years = draft.years.toggled(span)) },
                            modifier = focusFor("year", index)
                        )
                    }
                }
            }
            if (current.ratings.isNotEmpty()) {
                FilterSection("Puan") {
                    current.ratings.forEachIndexed { index, rating ->
                        JawChoiceChip(
                            label = "En az $rating",
                            selected = draft.minRating == rating,
                            onClick = { draft = draft.copy(minRating = if (draft.minRating == rating) 0 else rating) },
                            modifier = focusFor("rating", index)
                        )
                    }
                }
            }
            JawSwitchRow(
                title = "İzlenmemişler",
                description = if (isSeries) "Başladığın diziler gizlenir" else "Bitirdiğin filmler gizlenir",
                checked = draft.hideSeen,
                onCheckedChange = { draft = draft.copy(hideSeen = it) },
                modifier = focusFor("seen", 0)
            )
        }
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        JawButton(text = "Uygula", onClick = { onApply(draft) })
        if (draft.isActive || filter.isActive) {
            JawButton(
                text = "Süzgeci temizle",
                variant = JawButtonVariant.SECONDARY,
                onClick = { onApply(CatalogFilter()) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSection(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = JawColors.TextPrimary,
            fontSize = JawText.BodyProminent,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            chips()
        }
    }
}

private fun <T> Set<T>.toggled(value: T): Set<T> = if (value in this) this - value else this + value
