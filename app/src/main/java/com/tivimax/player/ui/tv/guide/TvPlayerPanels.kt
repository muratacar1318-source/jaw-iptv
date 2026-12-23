package com.tivimax.player.ui.tv.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/** Bilgi panelindeki kart: ilk ikisi "TV rehberi" ve "Geçmiş", kalanlar son izlenen kanallar. */
@Immutable
data class TvInfoCardUi(
    val key: String,
    val title: String,
    val subtitle: String = "",
    val icon: ImageVector? = null,
    val logo: String? = null,
    val progress: Float? = null
)

/** Kanal listesinin orta sütunundaki program satırı. */
@Immutable
data class TvScheduleRowUi(
    val key: String,
    val dayLabel: String,
    val timeText: String,
    val title: String,
    val isCurrent: Boolean = false,
    val hasArchive: Boolean = false,
    val hasReminder: Boolean = false
)

private val PanelScrim: Brush
    get() = Brush.verticalGradient(
        0f to Color.Transparent,
        0.28f to Color.Black.copy(alpha = 0.72f),
        1f to Color.Black.copy(alpha = 0.92f)
    )

/** Sol üstte grup adı, sağ üstte tarih ve saat; bilgi paneli ve hızlı menüyle birlikte görünür. */
@Composable
fun TvPlayerTopLine(groupName: String, dateTimeText: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.66f), Color.Transparent)))
            .padding(horizontal = 36.dp, vertical = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = groupName,
            color = Color.White.copy(alpha = 0.86f),
            fontSize = JawText.BodyProminent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = dateTimeText,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = JawText.BodyProminent,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            style = TabularNumbers
        )
    }
}

/**
 * Kanal bilgisi: logo, program, saat, ilerleme ve kalite rozetleri.
 * [cards] boşsa yalnız bilgi satırı görünür (kanal değiştirince kısa süre çıkan hâli).
 */
@Composable
fun TvInfoPanel(
    channel: TvChannelUi,
    program: TvProgramUi,
    nextProgramText: String,
    badges: List<String>,
    cards: List<TvInfoCardUi>,
    focusedCard: Int,
    quickItems: List<TvMenuItemUi>,
    focusedQuick: Int,
    showQuickItems: Boolean,
    onCardTap: (Int) -> Unit,
    onQuickTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(PanelScrim)
            .padding(top = 56.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            TvChannelLogo(channel.logo, channel.name, width = 104.dp, height = 74.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = if (channel.number > 0) "${channel.number}  ${channel.name}" else channel.name,
                    color = JawColors.OnAir,
                    fontSize = JawText.BodyProminent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TabularNumbers
                )
                Text(
                    text = program.title,
                    color = Color.White,
                    fontSize = JawText.ScreenTitle,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TvProgramTimeRow(program)
                    badges.forEach { TvBadge(it) }
                }
                if (nextProgramText.isNotBlank()) {
                    Text(
                        text = nextProgramText,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (cards.isNotEmpty()) {
            TvCardRow(cards = cards, focusedIndex = focusedCard, onTap = onCardTap)
        }
        if (showQuickItems) {
            TvQuickRow(items = quickItems, focusedIndex = focusedQuick, onTap = onQuickTap)
        }
    }
}

@Composable
private fun TvBadge(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.86f),
        fontSize = JawText.Secondary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        style = TabularNumbers, // Önbellek her saniye değişir; rozet titremesin
        modifier = Modifier
            .border(1.dp, Color.White.copy(alpha = 0.32f), JawShapes.Small)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
private fun TvCardRow(cards: List<TvInfoCardUi>, focusedIndex: Int, onTap: (Int) -> Unit) {
    val listState = rememberLazyListState()
    KeepRowVisible(listState, focusedIndex, cards.size)
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(cards, key = { _, card -> card.key }) { index, card ->
            val isFocused = index == focusedIndex
            val content = if (isFocused) JawColors.OnAccent else Color.White
            Column(
                modifier = Modifier
                    .size(width = 168.dp, height = 86.dp)
                    .clip(JawShapes.Medium)
                    .background(if (isFocused) JawColors.Accent else Color.White.copy(alpha = 0.10f))
                    .tvTap { onTap(index) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (card.icon != null) {
                        Icon(card.icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
                    } else {
                        TvChannelLogo(card.logo, card.title, width = 42.dp, height = 30.dp)
                    }
                    if (card.icon == null) {
                        Text(
                            text = card.title,
                            color = content,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = if (card.icon != null) card.title else card.subtitle,
                    color = if (card.icon != null) content else content.copy(alpha = 0.72f),
                    fontSize = if (card.icon != null) JawText.Body else JawText.Secondary,
                    fontWeight = if (card.icon != null) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (card.progress != null) {
                    TvThinProgress(
                        progress = card.progress,
                        modifier = Modifier.fillMaxWidth(),
                        color = if (isFocused) JawColors.OnAccent else JawColors.OnAir,
                        trackColor = content.copy(alpha = 0.2f)
                    )
                }
            }
        }
    }
}

/** Hızlı menü: altta yuvarlak simgeler; odaktaki simge beyaz dolar, adı altında yazar. */
@Composable
fun TvQuickMenu(
    items: List<TvMenuItemUi>,
    focusedIndex: Int,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(PanelScrim)
            .padding(top = 64.dp, bottom = 30.dp)
    ) {
        TvQuickRow(items, focusedIndex, onTap)
    }
}

@Composable
private fun TvQuickRow(items: List<TvMenuItemUi>, focusedIndex: Int, onTap: (Int) -> Unit) {
    val listState = rememberLazyListState()
    KeepRowVisible(listState, focusedIndex, items.size)
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
            val isFocused = index == focusedIndex
            Column(
                modifier = Modifier
                    .width(96.dp)
                    .tvTap { onTap(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(JawShapes.Pill)
                        .background(if (isFocused) JawColors.Accent else Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    item.icon?.let {
                        Icon(
                            imageVector = it,
                            contentDescription = item.label,
                            tint = when {
                                isFocused -> JawColors.OnAccent
                                item.isSelected -> JawColors.Gold
                                else -> Color.White
                            },
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
                Text(
                    text = item.label,
                    color = if (isFocused) Color.White else Color.White.copy(alpha = 0.66f),
                    fontSize = JawText.Secondary,
                    lineHeight = 16.sp,
                    fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Kanal listesinin sol sütunu: numara, logo, ad, yayındaki program ve ilerlemesi. */
@Composable
fun TvChannelListColumn(
    title: String,
    channels: List<TvChannelUi>,
    playingChannelId: Int?,
    focusedIndex: Int,
    hasFocus: Boolean,
    programFor: @Composable (index: Int, channel: TvChannelUi) -> TvProgramUi?,
    listState: LazyListState,
    onTap: (Int) -> Unit,
    onLongTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    KeepRowVisible(listState, focusedIndex, channels.size)
    // Satırlara hep aynı işlev verilir; gezinirken yalnız odağı değişen satırlar yeniden çizilir
    val currentTap by rememberUpdatedState(onTap)
    val currentLongTap by rememberUpdatedState(onLongTap)
    val tap = remember { { index: Int -> currentTap(index) } }
    val longTap = remember { { index: Int -> currentLongTap(index) } }
    Column(modifier = modifier.fillMaxHeight()) {
        PanelTitle(title)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            itemsIndexed(channels, key = { index, channel -> "${channel.id}_$index" }) { index, channel ->
                ChannelListRow(
                    index = index,
                    channel = channel,
                    program = programFor(index, channel),
                    isCurrentRow = index == focusedIndex,
                    isFocused = hasFocus && index == focusedIndex,
                    isPlaying = channel.id == playingChannelId,
                    onTap = tap,
                    onLongTap = longTap
                )
            }
        }
    }
}

@Composable
private fun ChannelListRow(
    index: Int,
    channel: TvChannelUi,
    program: TvProgramUi?,
    isCurrentRow: Boolean,
    isFocused: Boolean,
    isPlaying: Boolean,
    onTap: (Int) -> Unit,
    onLongTap: (Int) -> Unit
) {
    val content = if (isFocused) JawColors.OnAccent else JawColors.TextPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(JawShapes.Medium)
            .background(
                when {
                    isFocused -> JawColors.Accent
                    isCurrentRow -> JawColors.SurfaceAccent
                    else -> Color.Transparent
                }
            )
            .tvTap(onLongTap = { onLongTap(index) }, onTap = { onTap(index) })
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TvChannelLogo(channel.logo, channel.name, width = 54.dp, height = 40.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = if (channel.number > 0) "${channel.number}  ${channel.name}" else channel.name,
                color = if (isPlaying && !isFocused) JawColors.OnAir else content,
                fontSize = JawText.Body,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TabularNumbers
            )
            if (program != null && program.title.isNotBlank()) {
                Text(
                    text = program.title,
                    color = content.copy(alpha = 0.68f),
                    fontSize = JawText.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                program.progress?.let {
                    TvThinProgress(
                        progress = it,
                        modifier = Modifier.fillMaxWidth(),
                        color = if (isFocused) JawColors.OnAccent else JawColors.OnAir,
                        trackColor = content.copy(alpha = 0.16f)
                    )
                }
            }
        }
        if (isPlaying) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Oynuyor",
                tint = if (isFocused) JawColors.OnAccent else JawColors.OnAir,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Kanal listesinin orta sütunu: imlecin üstündeki kanalın gün gün programı. */
@Composable
fun TvScheduleColumn(
    title: String,
    rows: List<TvScheduleRowUi>,
    focusedIndex: Int,
    currentIndex: Int,
    hasFocus: Boolean,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    KeepRowVisible(listState, if (hasFocus) focusedIndex else currentIndex, rows.size)
    val currentTap by rememberUpdatedState(onTap)
    val tap = remember { { index: Int -> currentTap(index) } }
    Column(modifier = modifier.fillMaxHeight()) {
        PanelTitle(title)
        if (rows.isEmpty()) {
            Text(
                text = "Bu kanal için program bilgisi yok",
                color = JawColors.TextMuted,
                fontSize = JawText.Body,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
            return@Column
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                ScheduleRow(index = index, row = row, isFocused = hasFocus && index == focusedIndex, onTap = tap)
            }
        }
    }
}

@Composable
private fun ScheduleRow(index: Int, row: TvScheduleRowUi, isFocused: Boolean, onTap: (Int) -> Unit) {
    val content = when {
        isFocused -> JawColors.OnAccent
        row.isCurrent -> JawColors.OnAir
        else -> JawColors.TextPrimary
    }
    Column {
        if (row.dayLabel.isNotBlank()) {
            Text(
                text = row.dayLabel,
                color = JawColors.TextMuted,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 6.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(JawShapes.Pill)
                .background(if (isFocused) JawColors.Accent else Color.Transparent)
                .tvTap { onTap(index) }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = row.timeText,
                color = content.copy(alpha = 0.72f),
                fontSize = JawText.Body,
                maxLines = 1,
                style = TabularNumbers
            )
            Text(
                text = row.title,
                color = content,
                fontSize = JawText.Body,
                fontWeight = if (row.isCurrent || isFocused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (row.hasArchive) {
                Icon(Icons.Default.History, "Arşivden izlenebilir", tint = content, modifier = Modifier.size(15.dp))
            }
            if (row.hasReminder) {
                Icon(Icons.Default.NotificationsActive, "Hatırlatma var", tint = content, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun PanelTitle(text: String) {
    Text(
        text = text,
        color = JawColors.TextSecondary,
        fontSize = JawText.BodyProminent,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 12.dp)
    )
}

/** Program ayrıntısı: kanal listesinde sağdaki kart, uzun ▶ basınca tek başına panel. */
@Composable
fun TvProgramDetails(
    channelName: String,
    program: TvProgramUi?,
    modifier: Modifier = Modifier,
    maxDescriptionLines: Int = 8
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = channelName,
            color = JawColors.OnAir,
            fontSize = JawText.Body,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = program?.title ?: "Program bilgisi yok",
            color = JawColors.TextPrimary,
            fontSize = 19.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (program != null) {
            TvProgramTimeRow(program.copy(remainingText = "", progress = null))
            if (program.progress != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvThinProgress(program.progress, Modifier.weight(1f))
                    Text(program.remainingText, color = JawColors.TextSecondary, fontSize = JawText.Secondary, style = TabularNumbers)
                }
            }
            if (program.description.isNotBlank()) {
                Text(
                    text = program.description,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Body,
                    lineHeight = 20.sp,
                    maxLines = maxDescriptionLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Uzun ▶: yayındaki programın tam bilgisi. */
@Composable
fun TvProgramInfoPanel(channelName: String, program: TvProgramUi?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(400.dp)
            .background(JawColors.OverlayPanel)
            .padding(horizontal = 28.dp, vertical = 32.dp)
    ) {
        TvProgramDetails(channelName, program, maxDescriptionLines = 16)
    }
}

/** Kumandada tuşlanan kanal numarası ve eşleşen kanal. */
@Composable
fun TvNumberEntry(number: String, channel: TvChannelUi?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .widthIn(min = 150.dp, max = 280.dp)
            .clip(JawShapes.Medium)
            .background(JawColors.OverlayPanel)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.End
    ) {
        Text(
            text = number,
            color = JawColors.TextPrimary,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            style = TabularNumbers
        )
        if (channel != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvChannelLogo(channel.logo, channel.name, width = 30.dp, height = 22.dp)
                Text(
                    text = channel.name,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Kanal listesinin tamamı: solda kanallar, ortada program akışı, sağda (yayının altında) program bilgisi. */
@Composable
fun TvChannelsPanel(
    title: String,
    channels: List<TvChannelUi>,
    playingChannelId: Int?,
    focusedIndex: Int,
    focusedColumn: Int,
    programFor: @Composable (index: Int, channel: TvChannelUi) -> TvProgramUi?,
    channelListState: LazyListState,
    schedule: List<TvScheduleRowUi>,
    focusedSchedule: Int,
    currentSchedule: Int,
    detailProgram: TvProgramUi?,
    onChannelTap: (Int) -> Unit,
    onChannelLongTap: (Int) -> Unit,
    onScheduleTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showSchedule: Boolean = true
) {
    val focusedName = channels.getOrNull(focusedIndex)?.name.orEmpty()
    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = TvChannelsLayout.PreviewPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TvChannelListColumn(
            title = title,
            channels = channels,
            playingChannelId = playingChannelId,
            focusedIndex = focusedIndex,
            hasFocus = focusedColumn == 0,
            programFor = programFor,
            listState = channelListState,
            onTap = onChannelTap,
            onLongTap = onChannelLongTap,
            modifier = Modifier.width(TvChannelsLayout.ListWidth)
        )
        if (showSchedule) {
            TvScheduleColumn(
                title = focusedName,
                rows = schedule,
                focusedIndex = focusedSchedule,
                currentIndex = currentSchedule,
                hasFocus = focusedColumn == 1,
                onTap = onScheduleTap,
                modifier = Modifier.weight(1f)
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        TvProgramDetails(
            channelName = focusedName,
            program = detailProgram,
            modifier = Modifier
                .width(TvChannelsLayout.PreviewWidth)
                .padding(top = TvChannelsLayout.PreviewPadding + TvChannelsLayout.PreviewHeight + 16.dp)
        )
    }
}

/** Kanal listesi açıkken yayının sağ üstte küçüldüğü alan; video ve bilgi kartı aynı ölçüyü kullanır. */
object TvChannelsLayout {
    val ListWidth: Dp = 360.dp
    val PreviewWidth: Dp = 290.dp
    val PreviewHeight: Dp = 163.dp
    val PreviewPadding: Dp = 20.dp
}
