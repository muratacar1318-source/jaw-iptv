package com.tivimax.player.ui.tv

import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import com.tivimax.player.util.UserMessages
import androidx.compose.material.icons.filled.StarBorder
import com.tivimax.player.ui.design.JawEmptyState
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tivimax.player.R
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.jawBackdrop
import com.tivimax.player.ui.design.jawPanel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.SimpleDateFormat
import java.util.*

private data class PositionedGuideProgram(
    val program: EpgProgram?,
    val title: String,
    val timeText: String,
    val isCurrent: Boolean,
    val offsetX: Dp,
    val width: Dp,
    // G-060: Bitmiş program
    val isPast: Boolean = false,
    // G-061: Bitmiş ve arşivden izlenebilir (OK → geri izleme)
    val catchupAvailable: Boolean = false,
    // G-064: Bu program için hatırlatıcı kurulu (zil)
    val hasReminder: Boolean = false
)

// G-060: Toplu program rehberi şimdiden 6 saat geri – 48 saat ileri iner; ızgara 6 saat geri ile 24 saat ileri arasında gezilir.
// Geri izleme: listede arşivli kanal varsa ızgara, en uzun arşiv süresi kadar (en çok 7 gün) geriye gidebilir.
private const val GUIDE_MIN_OFFSET_HOURS = -6
private const val GUIDE_MAX_OFFSET_HOURS = 21 // 3 saatlik pencerenin sonu şimdiden 24 saat ileri

/**
 * Android TV Tam Program Rehberi
 * - Üst hero kartı: solda 16:9 canlı mini video önizleme + sağda kanal logosu, no, ad, aktif program,
 *   saat aralığı, ilerleme çubuğu ve 2 satır özet.
 * - Aksiyon çubuğu: [ Aktif Kategori ], [ -3 saat ], [ Şimdi ], [ +3 saat ], [ Geri ] hap butonları.
 * - Senkronize zaman cetveli: tek yatay kaydırma durumu (timelineScrollState) üzerinde 30'ar dakikalık
 *   saat dilimleri ve gerçek zaman ofsetli dikey mavi şimdiki zaman çizgisi.
 * - Kanal ve program ızgarası: zaman damgalarına oranlı konumlanan hücreleri ve detay diyaloğu.
 */
@OptIn(UnstableApi::class, FlowPreview::class)
@Composable
fun TvEpgGridScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onSelectChannel: (LiveStream) -> Unit = { channel ->
        viewModel.playLiveChannel(channel)
        onBack()
    }
) {
    BackHandler(enabled = true, onBack = onBack)

    val channels by viewModel.liveStreams.collectAsState()
    val epgSummaryMap by viewModel.epgSummaryMap.collectAsState()
    val epgProgramsMap by viewModel.epgProgramsMap.collectAsState()
    val pastProgramsMap by viewModel.pastProgramsMap.collectAsState()
    // G-064: Hatırlatıcısı olan programlar (kanal:başlangıç)
    val programReminders by viewModel.programReminders.collectAsState()
    val reminderKeys = remember(programReminders) { programReminders.mapTo(HashSet()) { it.key } }
    val selectedCategory by viewModel.selectedLiveCategory.collectAsState()
    val categories by viewModel.visibleLiveCategories.collectAsState()
    val favoriteIds by viewModel.favoriteLiveIds.collectAsState()
    val favoriteStreams by viewModel.favoriteLiveStreams.collectAsState()
    val recentChannels by viewModel.recentChannels.collectAsState()
    val activePreviewChannel by viewModel.activePreviewChannel.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val isPlayerScreen = currentScreen is Screen.Player

    var focusedProgram by remember { mutableStateOf<Pair<LiveStream, EpgProgram?>?>(null) }
    var selectedProgramDetail by remember { mutableStateOf<Pair<LiveStream, EpgProgram>?>(null) }
    var nowEpochSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    var windowOffsetHours by remember { mutableIntStateOf(0) }
    var nowJumpTick by remember { mutableIntStateOf(0) }
    var showCategoryPicker by remember { mutableStateOf(false) }

    val displayedChannels = remember(channels, selectedCategory, favoriteStreams, recentChannels) {
        when (selectedCategory) {
            "favorites" -> favoriteStreams
            "recents" -> recentChannels
            else -> channels
        }
    }

    // Geri izleme: arşivli kanal varsa en eski arşivli programa (arşiv süresi, en çok 7 gün) kadar geri gidilebilir
    val minOffsetHours = remember(displayedChannels) {
        val days = displayedChannels.maxOfOrNull {
            if (it.directSource.isNullOrBlank()) com.tivimax.player.data.epg.EpgWindow.archiveDays(it.tvArchive, it.tvArchiveDuration) else 0
        } ?: 0
        if (days > 0) -days * 24 else GUIDE_MIN_OFFSET_HOURS
    }
    LaunchedEffect(minOffsetHours) {
        if (windowOffsetHours < minOffsetHours) windowOffsetHours = minOffsetHours
    }

    val activeCategoryName = remember(selectedCategory, categories) {
        when (selectedCategory) {
            "favorites" -> "Favori Kanallar"
            "recents" -> "Son İzlenenler"
            "all", "" -> "Tüm Kanallar"
            else -> categories.firstOrNull { it.categoryId == selectedCategory }?.categoryName ?: "Tüm Kanallar"
        }
    }

    val gridListState = rememberLazyListState()
    val timelineScrollState = rememberScrollState()
    val initialChannelFocus = remember { FocusRequester() }
    var hasInitialFocused by remember { mutableStateOf(false) }

    // Aktif önizleme kanalı yoksa ilk kanalı önizlemeye al
    LaunchedEffect(displayedChannels) {
        if (activePreviewChannel == null && displayedChannels.isNotEmpty()) {
            viewModel.previewChannel(displayedChannels.first())
        }
    }

    // Açılışta aktif (veya ilk) kanal satırına odaklan
    val initialFocusChannelIndex = remember(displayedChannels, activePreviewChannel?.streamId) {
        val idx = displayedChannels.indexOfFirst { it.streamId == activePreviewChannel?.streamId }
        if (idx >= 0) idx else 0
    }

    LaunchedEffect(displayedChannels.isNotEmpty()) {
        if (!hasInitialFocused && displayedChannels.isNotEmpty()) {
            runCatching {
                gridListState.scrollToItem((initialFocusChannelIndex - 1).coerceAtLeast(0))
            }
            delay(60L)
            if (initialChannelFocus.requestFocusSafely()) {
                hasInitialFocused = true
            }
        }
    }

    // Görünür kanallar için toplu ve gecikmeli EPG yüklemesi
    LaunchedEffect(gridListState, displayedChannels) {
        snapshotFlow {
            gridListState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                displayedChannels.getOrNull(info.index)?.streamId
            }
        }
            .distinctUntilChanged()
            .debounce(150L)
            .collect { visibleIds ->
                if (visibleIds.isNotEmpty()) {
                    viewModel.loadEpgSummariesBatch(visibleIds)
                }
            }
    }

    // Canlı saat ve şimdiki zaman çizgisi ofseti güncelleme
    LaunchedEffect(Unit) {
        while (true) {
            nowEpochSec = System.currentTimeMillis() / 1000L
            delay(15_000L)
        }
    }

    // Zaman penceresi değiştiğinde veya "Şimdi" basıldığında ortak zaman çizelgesini başa al
    LaunchedEffect(windowOffsetHours, nowJumpTick) {
        if (nowJumpTick > 0 || windowOffsetHours != 0) {
            runCatching { timelineScrollState.animateScrollTo(0) }
        }
    }

    val currentTimeText = remember(nowEpochSec / 60L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowEpochSec * 1000L))
    }

    // 3 saatlik (180 dk) senkronize zaman penceresi: 6.dp/dk -> 1080.dp toplam genişlik
    val dpPerMinute = 6.dp
    val totalTimelineMinutes = 180
    val totalTimelineWidth = dpPerMinute * totalTimelineMinutes
    val slotWidth = dpPerMinute * 30 // 180.dp her 30 dk dilimi

    val windowStartSec = remember(nowEpochSec / 60L, windowOffsetHours, nowJumpTick) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowEpochSec * 1000L
            val min = get(Calendar.MINUTE)
            set(Calendar.MINUTE, if (min < 30) 0 else 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.HOUR_OF_DAY, windowOffsetHours)
        }
        cal.timeInMillis / 1000L
    }
    val windowEndSec = windowStartSec + totalTimelineMinutes * 60L

    // G-061: Geçmiş saatlere gidilince görünen kanalların o penceredeki bitmiş programları (rehber veritabanından) yüklenir
    LaunchedEffect(gridListState, displayedChannels, windowStartSec, windowOffsetHours < 0) {
        if (windowOffsetHours >= 0) return@LaunchedEffect
        snapshotFlow {
            gridListState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                displayedChannels.getOrNull(info.index)?.streamId
            }
        }
            .distinctUntilChanged()
            .debounce(150L)
            .collect { visibleIds ->
                if (visibleIds.isNotEmpty()) viewModel.loadPastPrograms(visibleIds, windowStartSec * 1000L)
            }
    }

    val timeSlots = remember(windowStartSec) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        List(6) { idx ->
            sdf.format(Date((windowStartSec + idx * 1800L) * 1000L))
        }
    }

    val windowRangeLabel = remember(windowStartSec, windowOffsetHours) {
        val sdfTime = SimpleDateFormat("HH:mm", Locale.getDefault())
        val startStr = sdfTime.format(Date(windowStartSec * 1000L))
        val endStr = sdfTime.format(Date(windowEndSec * 1000L))
        if (windowOffsetHours == 0) {
            "$startStr - $endStr"
        } else {
            val sdfDay = SimpleDateFormat("dd MMM", Locale("tr", "TR"))
            "${sdfDay.format(Date(windowStartSec * 1000L))} • $startStr - $endStr"
        }
    }

    val isNowInWindow = nowEpochSec in windowStartSec..windowEndSec
    val nowOffsetDp = (dpPerMinute * ((nowEpochSec - windowStartSec).toFloat() / 60f))
        .coerceIn(0.dp, (totalTimelineWidth - 2.dp).coerceAtLeast(0.dp))

    val channelRailWidth = 224.dp
    val timelineGap = 6.dp

    val handleChannelClick: (LiveStream) -> Unit = { channel ->
        if (activePreviewChannel?.streamId == channel.streamId) {
            onSelectChannel(channel)
        } else {
            viewModel.previewChannel(channel)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .jawBackdrop()
            .padding(14.dp)
    ) {
        // ==========================================
        // 1. ÜST HERO KARTI (16:9 CANLI MİNİ ÖNİZLEME + DETAYLAR)
        // ==========================================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .jawPanel(JawShapes.Large)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val heroChannel = focusedProgram?.first ?: activePreviewChannel ?: displayedChannels.firstOrNull()
                val heroEpg = focusedProgram?.second ?: heroChannel?.let { epgSummaryMap[it.streamId] }
                val latestClickTarget by rememberUpdatedState(activePreviewChannel ?: heroChannel)
                val latestOnSelectChannel by rememberUpdatedState(onSelectChannel)
                val onPreviewClick = remember {
                    {
                        val target = latestClickTarget
                        if (target != null) latestOnSelectChannel(target)
                    }
                }

                // SOL: 16:9 Canlı Mini Video Önizleme Kutusu (TextureView, izole bileşen)
                TvEpgPreviewBox(
                    viewModel = viewModel,
                    activePreviewChannel = activePreviewChannel,
                    isPlayerScreen = isPlayerScreen,
                    onClick = onPreviewClick,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(16f / 9f)
                )

                // SAĞ: Kanal Logosu, Numarası, Adı, Aktif Program, Saat, İlerleme ve 2 Satır Özet
                if (heroChannel != null) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(JawShapes.Small)
                                    .background(JawColors.SurfaceAccent)
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncShimmerImage(
                                    model = heroChannel.streamIcon,
                                    contentDescription = heroChannel.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                    placeholderIcon = Icons.Default.Tv
                                )
                            }

                            val numTitle = if (heroChannel.num > 0) {
                                "${heroChannel.num}. ${heroChannel.name}"
                            } else {
                                heroChannel.name
                            }
                            Text(
                                text = numTitle,
                                color = JawColors.TextPrimary,
                                fontSize = JawText.SectionTitle,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = JawColors.Accent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = currentTimeText,
                                    color = JawColors.TextPrimary,
                                    fontSize = JawText.BodyProminent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(5.dp))

                        Text(
                            text = heroEpg?.getDecodedTitle() ?: heroChannel.currentProgram ?: "Canlı yayın",
                            color = JawColors.TextPrimary.copy(alpha = 0.94f),
                            fontSize = JawText.Body,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        val timeStr = heroEpg?.getFormattedTime()
                        if (!timeStr.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = timeStr,
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (heroEpg != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            JawProgressBar(
                                progress = heroEpg.getProgressFraction() ?: 0f,
                                modifier = Modifier.fillMaxWidth(0.75f)
                            )
                        }

                        val heroDesc = heroEpg?.getDecodedDescription()?.takeIf { it.isNotBlank() }
                        if (heroDesc != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = heroDesc,
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Secondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "Program rehberi",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.SectionTitle,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // ==========================================
        // 2. STREAMVAULT AKSİYON ÇUBUĞU: [ Aktif Kategori ] [ -3 saat ] [ Şimdi ] [ +3 saat ] [ Geri ]
        // ==========================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GuideToolbarPill(
                label = activeCategoryName,
                trailingIcon = Icons.Default.ExpandMore,
                minWidth = 170.dp,
                onClick = { showCategoryPicker = true }
            )

            // Geri izleme: arşiv günlerce sürebildiği için hızlı geri atlama
            if (minOffsetHours <= -24) {
                GuideToolbarPill(
                    label = "-1 gün",
                    leadingIcon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    onClick = { windowOffsetHours = (windowOffsetHours - 24).coerceAtLeast(minOffsetHours) }
                )
            }

            GuideToolbarPill(
                label = "-3 saat",
                leadingIcon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                onClick = { windowOffsetHours = (windowOffsetHours - 3).coerceAtLeast(minOffsetHours) }
            )

            GuideToolbarPill(
                label = "Şimdi",
                isHighlighted = windowOffsetHours == 0,
                onClick = {
                    windowOffsetHours = 0
                    nowJumpTick++
                }
            )

            GuideToolbarPill(
                label = "+3 saat",
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = { windowOffsetHours = (windowOffsetHours + 3).coerceAtMost(GUIDE_MAX_OFFSET_HOURS) }
            )

            GuideToolbarPill(
                label = "Geri",
                leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = onBack
            )

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = "${displayedChannels.size} kanal • $windowRangeLabel",
                color = JawColors.TextMuted,
                fontSize = JawText.Caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // ==========================================
        // 3. SENKRONİZE ZAMAN CETVELİ + DİKEY MAVİ ŞİMDİKİ ZAMAN ÇİZGİSİ
        // ==========================================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                modifier = Modifier
                    .width(channelRailWidth)
                    .fillMaxHeight()
                    .padding(start = 8.dp, bottom = 4.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                Text(
                    text = "Kanallar",
                    color = JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.width(timelineGap))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(timelineScrollState)
            ) {
                Box(
                    modifier = Modifier
                        .width(totalTimelineWidth)
                        .fillMaxHeight()
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        timeSlots.forEach { slot ->
                            Column(
                                modifier = Modifier
                                    .width(slotWidth)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = slot,
                                    color = JawColors.TextSecondary,
                                    fontSize = JawText.Caption,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(7.dp)
                                        .background(JawColors.Border)
                                )
                            }
                        }
                    }

                    // Gerçek zaman ofsetli dikey mavi şimdiki zaman göstergesi
                    if (isNowInWindow) {
                        Box(
                            modifier = Modifier
                                .offset(x = (nowOffsetDp - 2.dp).coerceAtLeast(0.dp))
                                .align(Alignment.TopStart)
                                .size(6.dp)
                                .clip(JawShapes.Pill)
                                .background(JawColors.Accent)
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = nowOffsetDp)
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(JawColors.Accent)
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            color = JawColors.Border.copy(alpha = 0.4f),
            thickness = 0.5.dp
        )

        Spacer(modifier = Modifier.height(4.dp))

        // ==========================================
        // 4. STREAMVAULT KANAL & PROGRAM IZGARASI (SENKRONİZE YATAY KAYDIRMA)
        // ==========================================
        if (displayedChannels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (selectedCategory == "favorites") {
                    JawEmptyState(
                        icon = Icons.Default.StarBorder,
                        title = "Henüz favorin yok",
                        message = "Bir kanalda ya da filmde ☆ simgesini seç."
                    )
                } else {
                    JawEmptyState(
                        icon = Icons.Default.FolderOpen,
                        title = "Bu kategoride içerik yok"
                    )
                }
            }
        } else {
            LazyColumn(
                state = gridListState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(
                    items = displayedChannels,
                    key = { index, channel -> "epg_ch_${channel.streamId}_${channel.categoryId}_$index" }
                ) { index, channel ->
                    val epg = epgSummaryMap[channel.streamId]
                    val upcomingPrograms = epgProgramsMap[channel.streamId]
                    val pastPrograms = pastProgramsMap[channel.streamId]
                    val channelPrograms = remember(upcomingPrograms, pastPrograms) {
                        if (pastPrograms.isNullOrEmpty()) upcomingPrograms
                        else (pastPrograms + upcomingPrograms.orEmpty()).distinctBy { it.startTimestamp }
                    }
                    val isFav = favoriteIds.contains(channel.streamId.toString())
                    val isCurrentPreview = activePreviewChannel?.streamId == channel.streamId
                    val isInitialFocusTarget = index == initialFocusChannelIndex

                    val positionedBlocks = remember(
                        channelPrograms,
                        epg,
                        channel.currentProgram,
                        channel.nextProgram,
                        windowStartSec,
                        windowEndSec,
                        nowEpochSec,
                        windowOffsetHours,
                        reminderKeys
                    ) {
                        val result = mutableListOf<PositionedGuideProgram>()
                        val validTimestamped = channelPrograms
                            ?.filter { it.startTimestamp > 0L && it.stopTimestamp > it.startTimestamp }
                            ?.filter { it.stopTimestamp > windowStartSec && it.startTimestamp < windowEndSec }
                            ?.sortedBy { it.startTimestamp }
                            .orEmpty()

                        if (validTimestamped.isNotEmpty()) {
                            validTimestamped.forEach { prog ->
                                val visStart = maxOf(prog.startTimestamp, windowStartSec)
                                val visEnd = minOf(prog.stopTimestamp, windowEndSec)
                                val startMin = (visStart - windowStartSec).toFloat() / 60f
                                val durMin = ((visEnd - visStart).toFloat() / 60f).coerceAtLeast(1f)
                                val offsetX = dpPerMinute * startMin
                                val rawWidth = dpPerMinute * durMin
                                val maxAvail = (totalTimelineWidth - offsetX).coerceAtLeast(0.dp)
                                val blockWidth = (rawWidth - 4.dp).coerceAtLeast(36.dp).coerceAtMost(maxAvail)
                                if (blockWidth >= 24.dp) {
                                    val isCurrent = nowEpochSec in prog.startTimestamp until prog.stopTimestamp ||
                                        (prog.nowPlaying == 1 && prog.stopTimestamp > nowEpochSec)
                                    val isPast = !isCurrent && prog.stopTimestamp <= nowEpochSec
                                    result.add(
                                        PositionedGuideProgram(
                                            program = prog,
                                            title = prog.getDecodedTitle(),
                                            timeText = prog.getFormattedTime(),
                                            isCurrent = isCurrent,
                                            offsetX = offsetX,
                                            width = blockWidth,
                                            isPast = isPast,
                                            catchupAvailable = isPast &&
                                                viewModel.isCatchupAvailable(channel, prog, nowEpochSec * 1000L),
                                            hasReminder = !isPast && !isCurrent && reminderKeys.isNotEmpty() &&
                                                "${channel.streamId}:${prog.startTimestamp * 1000L}" in reminderKeys
                                        )
                                    )
                                }
                            }
                        } else if (epg != null && epg.startTimestamp > 0L && epg.stopTimestamp > epg.startTimestamp &&
                            epg.stopTimestamp > windowStartSec && epg.startTimestamp < windowEndSec
                        ) {
                            val visStart = maxOf(epg.startTimestamp, windowStartSec)
                            val visEnd = minOf(epg.stopTimestamp, windowEndSec)
                            val startMin = (visStart - windowStartSec).toFloat() / 60f
                            val durMin = ((visEnd - visStart).toFloat() / 60f).coerceAtLeast(1f)
                            val offsetX = dpPerMinute * startMin
                            val maxAvail = (totalTimelineWidth - offsetX).coerceAtLeast(0.dp)
                            val blockWidth = (dpPerMinute * durMin - 4.dp).coerceAtLeast(60.dp).coerceAtMost(maxAvail)
                            val isCurrent = epg.nowPlaying == 1 || (nowEpochSec in epg.startTimestamp..epg.stopTimestamp)
                            result.add(
                                PositionedGuideProgram(
                                    program = epg,
                                    title = epg.getDecodedTitle(),
                                    timeText = epg.getFormattedTime(),
                                    isCurrent = isCurrent,
                                    offsetX = offsetX,
                                    width = blockWidth
                                )
                            )
                        } else if (windowOffsetHours == 0) {
                            val nowTitle = epg?.getDecodedTitle() ?: channel.currentProgram ?: "Canlı yayın"
                            val nowTime = epg?.getFormattedTime() ?: "Şu an yayında"
                            val hasNext = !channel.nextProgram.isNullOrBlank()
                            val firstWidth = if (hasNext) (dpPerMinute * 60) - 4.dp else totalTimelineWidth - 4.dp
                            result.add(
                                PositionedGuideProgram(
                                    program = epg,
                                    title = nowTitle,
                                    timeText = nowTime,
                                    isCurrent = true,
                                    offsetX = 0.dp,
                                    width = firstWidth
                                )
                            )
                            if (hasNext) {
                                val nextOffset = dpPerMinute * 60
                                result.add(
                                    PositionedGuideProgram(
                                        program = null,
                                        title = channel.nextProgram!!,
                                        timeText = "Sonraki program",
                                        isCurrent = false,
                                        offsetX = nextOffset,
                                        width = (totalTimelineWidth - nextOffset - 4.dp).coerceAtLeast(120.dp)
                                    )
                                )
                            }
                        } else {
                            result.add(
                                PositionedGuideProgram(
                                    program = null,
                                    title = "Bu kanal için program bilgisi yok",
                                    timeText = windowRangeLabel,
                                    isCurrent = false,
                                    offsetX = 0.dp,
                                    width = totalTimelineWidth - 4.dp
                                )
                            )
                        }
                        result
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // SOL: Sade Kanal Hücresi (Tek Odak Hedefi, çerçevesiz sakin yüzey)
                        var isChannelFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .width(channelRailWidth)
                                .fillMaxHeight()
                                .then(if (isInitialFocusTarget) Modifier.focusRequester(initialChannelFocus) else Modifier)
                                .dpadFocusable(
                                    focusedBorderColor = JawColors.FocusBorder,
                                    shape = JawShapes.Small,
                                    scale = 1.015f,
                                    onFocusStateChange = { focused ->
                                        isChannelFocused = focused
                                        if (focused) {
                                            focusedProgram = Pair(channel, epg)
                                        }
                                    },
                                    onClick = { handleChannelClick(channel) }
                                )
                                .clip(JawShapes.Small)
                                .background(
                                    when {
                                        isChannelFocused -> JawColors.SurfaceVariant
                                        isCurrentPreview -> JawColors.SurfaceElevated
                                        else -> JawColors.Surface.copy(alpha = 0.72f)
                                    }
                                )
                        ) {
                            if (isCurrentPreview) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(start = 2.dp)
                                        .width(3.dp)
                                        .height(30.dp)
                                        .clip(JawShapes.Pill)
                                        .background(JawColors.Accent)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(JawShapes.Small)
                                        .background(JawColors.SurfaceAccent.copy(alpha = 0.7f))
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncShimmerImage(
                                        model = channel.streamIcon,
                                        contentDescription = channel.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                        placeholderIcon = Icons.Default.Tv
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val prefix = if (channel.num > 0) "${channel.num}. " else ""
                                    Text(
                                        text = "$prefix${channel.name}",
                                        color = if (isCurrentPreview || isChannelFocused) JawColors.TextPrimary else JawColors.TextPrimary.copy(alpha = 0.92f),
                                        fontSize = JawText.Secondary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subtitle = epg?.getDecodedTitle()?.takeIf { it.isNotBlank() }
                                        ?: channel.currentProgram?.takeIf { it.isNotBlank() }
                                    if (subtitle != null) {
                                        Text(
                                            text = subtitle,
                                            color = JawColors.TextMuted,
                                            fontSize = JawText.Caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (channel.tvArchive == 1) {
                                    Box(
                                        modifier = Modifier
                                            .clip(JawShapes.Pill)
                                            .background(JawColors.Accent.copy(alpha = 0.16f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Arşiv",
                                            color = JawColors.Accent,
                                            fontSize = JawText.Caption,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                } else if (isFav) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = JawColors.Gold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(timelineGap))

                        // SAĞ: Ortak timelineScrollState ile Senkronize Program Blokları + Şimdiki Zaman Çizgisi
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(JawShapes.Small)
                                .background(JawColors.Surface.copy(alpha = 0.72f))
                                .horizontalScroll(timelineScrollState)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(totalTimelineWidth)
                                    .fillMaxHeight()
                                    .padding(vertical = 3.dp)
                            ) {
                                positionedBlocks.forEach { block ->
                                    GuideProgramCell(
                                        title = block.title,
                                        timeText = block.timeText,
                                        isCurrent = block.isCurrent,
                                        width = block.width,
                                        showArchiveIcon = block.catchupAvailable,
                                        showReminderIcon = block.hasReminder,
                                        modifier = Modifier
                                            .offset(x = block.offsetX)
                                            .alpha(if (block.isPast && !block.catchupAvailable) 0.45f else 1f),
                                        onFocused = { focusedProgram = Pair(channel, block.program ?: epg) },
                                        onClick = {
                                            val prog = block.program
                                            if (block.isPast) {
                                                // G-061: Arşivi olan bitmiş program → geri izleme; arşivsiz olan açılmaz
                                                if (prog != null && block.catchupAvailable) {
                                                    viewModel.playCatchup(channel, prog)
                                                } else {
                                                    UserMessages.show("Bu program için arşiv yok")
                                                }
                                            } else if (prog != null) {
                                                selectedProgramDetail = Pair(channel, prog)
                                            } else {
                                                selectedProgramDetail = Pair(
                                                    channel,
                                                    EpgProgram(
                                                        title = block.title,
                                                        description = "",
                                                        nowPlaying = if (block.isCurrent) 1 else 0
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }

                                // Zaman çizelgesiyle piksel piksel hizalı dikey mavi şimdiki zaman çizgisi
                                if (isNowInWindow) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = nowOffsetDp)
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(JawColors.Accent.copy(alpha = 0.65f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Program Detay Diyaloğu
    selectedProgramDetail?.let { (channel, program) ->
        val watchButtonFocus = remember(channel.streamId, program.startTimestamp, program.title) { FocusRequester() }
        val isCurrentPreview = activePreviewChannel?.streamId == channel.streamId
        val isLiveNow = program.nowPlaying == 1 ||
            (program.startTimestamp > 0L && program.stopTimestamp > 0L && nowEpochSec in program.startTimestamp..program.stopTimestamp)
        val progProgress = if (program.startTimestamp > 0L && program.stopTimestamp > program.startTimestamp && isLiveNow) {
            ((nowEpochSec - program.startTimestamp).toFloat() / (program.stopTimestamp - program.startTimestamp).toFloat())
                .coerceIn(0.05f, 0.98f)
        } else null
        val desc = program.getDecodedDescription()

        LaunchedEffect(channel.streamId, program.startTimestamp, program.title) {
            delay(40L)
            watchButtonFocus.requestFocusSafely()
        }

        Dialog(onDismissRequest = { selectedProgramDetail = null }) {
            Column(
                modifier = Modifier
                    .widthIn(min = 380.dp, max = 520.dp)
                    .heightIn(max = 460.dp)
                    .jawPanel(JawShapes.Large)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Kanal Başlığı
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(JawShapes.Small)
                            .background(JawColors.SurfaceAccent)
                            .padding(5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncShimmerImage(
                            model = channel.streamIcon,
                            contentDescription = channel.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                            placeholderIcon = Icons.Default.Tv
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            color = JawColors.Accent,
                            fontSize = JawText.Body,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isLiveNow) {
                                Box(
                                    modifier = Modifier
                                        .clip(JawShapes.Small)
                                        .background(JawColors.Live)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Canlı",
                                        color = Color.White,
                                        fontSize = JawText.Caption,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = program.getFormattedTime(),
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Program Başlığı
                Text(
                    text = program.getDecodedTitle(),
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (progProgress != null) {
                    JawProgressBar(
                        progress = progProgress,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Program Açıklaması
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = if (desc.isNotBlank()) desc else "Bu program için detaylı özet bilgisi bulunmuyor.",
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Body
                    )
                }

                HorizontalDivider(color = JawColors.Border, thickness = 0.5.dp)

                // Aksiyon Butonları
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = JawShapes.Medium,
                        color = JawColors.Accent,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .focusRequester(watchButtonFocus)
                            .dpadFocusable(
                                shape = JawShapes.Medium,
                                focusedBorderColor = Color.White,
                                scale = 1.03f,
                                onClick = {
                                    selectedProgramDetail = null
                                    onSelectChannel(channel)
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = JawColors.OnAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Kanalı İzle",
                                color = JawColors.OnAccent,
                                fontSize = JawText.Body,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (!isCurrentPreview) {
                        GuideToolbarPill(
                            label = "Önizle",
                            onClick = {
                                selectedProgramDetail = null
                                viewModel.previewChannel(channel)
                            }
                        )
                    }

                    GuideToolbarPill(
                        label = "Kapat",
                        leadingIcon = Icons.Default.Close,
                        onClick = { selectedProgramDetail = null }
                    )
                }

                // G-064: Gelecekteki program → "Hatırlat" / "Hatırlatmayı kaldır"
                if (program.startTimestamp > nowEpochSec) {
                    val hasReminder = "${channel.streamId}:${program.startTimestamp * 1000L}" in reminderKeys
                    GuideToolbarPill(
                        label = if (hasReminder) "Hatırlatmayı kaldır" else "Hatırlat",
                        leadingIcon = if (hasReminder) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive,
                        isHighlighted = hasReminder,
                        onClick = { viewModel.toggleProgramReminder(channel, program) }
                    )
                }
            }
        }
    }

    // Kategori Seçim Penceresi (Tek Odak Hedefli)
    if (showCategoryPicker) {
        val pickerCategories = remember(categories) {
            categories.filter { it.categoryId != "all" }.distinctBy { it.categoryId }
        }
        Dialog(onDismissRequest = { showCategoryPicker = false }) {
            Column(
                modifier = Modifier
                    .widthIn(min = 320.dp, max = 420.dp)
                    .heightIn(max = 460.dp)
                    .jawPanel(JawShapes.Large)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Kategori seç",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.SectionTitle,
                        fontWeight = FontWeight.Bold
                    )
                    GuideToolbarPill(
                        label = "Kapat",
                        onClick = { showCategoryPicker = false }
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item(key = "pick_all") {
                        GuideCategoryPickerRow(
                            title = "Tüm Kanallar",
                            count = 0,
                            isSelected = selectedCategory == "all" || selectedCategory.isEmpty(),
                            onClick = {
                                viewModel.loadLiveStreams("all")
                                showCategoryPicker = false
                            }
                        )
                    }
                    item(key = "pick_fav") {
                        GuideCategoryPickerRow(
                            title = "Favori Kanallar",
                            count = favoriteIds.size,
                            isSelected = selectedCategory == "favorites",
                            onClick = {
                                viewModel.selectedLiveCategory.value = "favorites"
                                showCategoryPicker = false
                            }
                        )
                    }
                    item(key = "pick_recents") {
                        GuideCategoryPickerRow(
                            title = "Son İzlenenler",
                            count = recentChannels.size,
                            isSelected = selectedCategory == "recents",
                            onClick = {
                                viewModel.selectedLiveCategory.value = "recents"
                                showCategoryPicker = false
                            }
                        )
                    }
                    itemsIndexed(
                        items = pickerCategories,
                        key = { index, cat -> "pick_${cat.categoryId}_$index" }
                    ) { _, category ->
                        GuideCategoryPickerRow(
                            title = category.categoryName,
                            count = category.itemCount,
                            isSelected = selectedCategory == category.categoryId,
                            onClick = {
                                viewModel.loadLiveStreams(category.categoryId)
                                showCategoryPicker = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TvEpgPreviewBox(
    viewModel: MainViewModel,
    activePreviewChannel: LiveStream?,
    isPlayerScreen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playerInstanceVersion by viewModel.playerManager.playerInstanceVersion.collectAsState()
    var previewPlayerView by remember { mutableStateOf<PlayerView?>(null) }
    var isPreviewFocused by remember { mutableStateOf(false) }

    LaunchedEffect(
        previewPlayerView,
        playerInstanceVersion,
        activePreviewChannel?.streamId,
        isPlayerScreen
    ) {
        val view = previewPlayerView ?: return@LaunchedEffect
        if (!isPlayerScreen) {
            viewModel.playerManager.attachView(view, isPrimary = false, tag = "TvEpgGrid-preview")
        }
    }

    Box(
        modifier = modifier
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                scale = 1.0f,
                onClick = onClick,
                onFocusStateChange = { isPreviewFocused = it }
            )
            .clip(JawShapes.Medium)
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (!isPlayerScreen) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                        useController = false
                        setKeepContentOnPlayerReset(true)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isFocusable = false
                        isFocusableInTouchMode = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        previewPlayerView = this
                        viewModel.playerManager.attachView(this, isPrimary = false, tag = "TvEpgGrid-preview")
                    }
                },
                update = { /* Yeniden çizimde attachView çağırma; LaunchedEffect yönetir */ },
                onRelease = { playerView ->
                    if (previewPlayerView === playerView) {
                        previewPlayerView = null
                    }
                    viewModel.playerManager.detachView(playerView, tag = "TvEpgGrid-preview")
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        TvEpgPreviewStatusOverlay(
            viewModel = viewModel,
            activePreviewChannel = activePreviewChannel,
            isPreviewFocused = isPreviewFocused
        )
    }
}

@Composable
private fun BoxScope.TvEpgPreviewStatusOverlay(
    viewModel: MainViewModel,
    activePreviewChannel: LiveStream?,
    isPreviewFocused: Boolean
) {
    val isPreviewBuffering by viewModel.playerManager.isBuffering.collectAsState()
    val isPreviewPlaying by viewModel.playerManager.isPlaying.collectAsState()
    val previewError by viewModel.playerManager.errorMessage.collectAsState()

    if (previewError != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = previewError ?: "",
                color = JawColors.TextPrimary,
                fontSize = JawText.Caption,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else if (activePreviewChannel != null && isPreviewBuffering) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(JawShapes.Small)
                        .background(JawColors.SurfaceAccent.copy(alpha = 0.85f))
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncShimmerImage(
                        model = activePreviewChannel.streamIcon,
                        contentDescription = activePreviewChannel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                        placeholderIcon = Icons.Default.Tv
                    )
                }
                Text(
                    text = activePreviewChannel.name,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                CircularProgressIndicator(
                    color = JawColors.Accent,
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            }
        }
    } else if (activePreviewChannel != null && (isPreviewPlaying || isPreviewFocused)) {
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .clip(JawShapes.Small)
                .background(JawColors.OverlayPill)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(JawShapes.Pill)
                    .background(JawColors.Live)
            )
            Text(
                text = if (isPreviewFocused) "Tam ekran (OK)" else "Canlı",
                color = Color.White,
                fontSize = JawText.Caption,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun GuideToolbarPill(
    label: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    minWidth: Dp = 0.dp,
    isHighlighted: Boolean = false,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        shape = JawShapes.Medium,
        color = when {
            isFocused -> JawColors.SurfaceVariant
            isHighlighted -> JawColors.Accent.copy(alpha = 0.16f)
            else -> JawColors.SurfaceElevated
        },
        modifier = Modifier
            .height(38.dp)
            .widthIn(min = minWidth, max = 260.dp)
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                scale = 1.02f,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (isFocused || isHighlighted) JawColors.Accent else JawColors.TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                color = if (isHighlighted && !isFocused) JawColors.Accent else JawColors.TextPrimary,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = if (isFocused || isHighlighted) JawColors.Accent else JawColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun GuideProgramCell(
    title: String,
    timeText: String,
    isCurrent: Boolean,
    width: Dp,
    modifier: Modifier = Modifier,
    showArchiveIcon: Boolean = false,
    showReminderIcon: Boolean = false,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Small,
                scale = 1.01f,
                onFocusStateChange = { focused ->
                    isFocused = focused
                    if (focused) onFocused()
                },
                onClick = onClick
            )
            .clip(JawShapes.Small)
            .background(
                when {
                    isFocused -> JawColors.SurfaceVariant
                    isCurrent -> JawColors.Accent.copy(alpha = 0.16f)
                    else -> JawColors.SurfaceElevated.copy(alpha = 0.62f)
                }
            )
    ) {
        if (isCurrent && !isFocused) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(2.dp)
                    .fillMaxHeight(0.65f)
                    .clip(JawShapes.Pill)
                    .background(JawColors.Accent)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    color = when {
                        isFocused -> JawColors.TextPrimary
                        isCurrent -> JawColors.Accent
                        else -> JawColors.TextPrimary.copy(alpha = 0.92f)
                    },
                    fontSize = JawText.Secondary,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = timeText,
                    color = if (isFocused) JawColors.TextSecondary else JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isCurrent) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = JawColors.Accent,
                    modifier = Modifier.size(14.dp)
                )
            } else if (showArchiveIcon) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = "Geri izleme",
                    tint = JawColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            } else if (showReminderIcon) {
                // G-064: Hatırlatıcı kurulu
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = "Hatırlatıcı kuruldu",
                    tint = JawColors.Accent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun GuideCategoryPickerRow(
    title: String,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .dpadFocusable(
                shape = JawShapes.Small,
                focusedBorderColor = JawColors.FocusBorder,
                scale = 1.015f,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
            .clip(JawShapes.Small)
            .background(
                when {
                    isFocused -> JawColors.SurfaceVariant
                    isSelected -> JawColors.SurfaceElevated
                    else -> Color.Transparent
                }
            )
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 2.dp)
                    .width(3.dp)
                    .height(22.dp)
                    .clip(JawShapes.Pill)
                    .background(JawColors.Accent)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = if (isSelected) JawColors.Accent else JawColors.TextPrimary,
                fontSize = JawText.Body,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (count > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$count",
                    color = if (isSelected) JawColors.Accent else JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
