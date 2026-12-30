package com.tivimax.player.ui.tv

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CalendarViewDay
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveFromQueue
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.player.AspectRatioMode
import com.tivimax.player.player.VideoQuality
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.extractQualityBadges
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.live.groups.AddToGroupDialog
import com.tivimax.player.ui.player.DualViewSplitScreen
import com.tivimax.player.ui.tv.guide.GuideBlock
import com.tivimax.player.ui.tv.guide.GuideProgram
import com.tivimax.player.ui.tv.guide.TvChannelsLayout
import com.tivimax.player.ui.tv.guide.TvChannelsPanel
import com.tivimax.player.ui.tv.guide.TvGroupsPanel
import com.tivimax.player.ui.tv.guide.TvInfoCardUi
import com.tivimax.player.ui.tv.guide.TvInfoPanel
import com.tivimax.player.ui.tv.guide.TvKey
import com.tivimax.player.ui.tv.guide.TvKeyDispatcher
import com.tivimax.player.ui.tv.guide.TvMenuItemUi
import com.tivimax.player.ui.tv.guide.TvNumberEntry
import com.tivimax.player.ui.tv.guide.TvPlayerCounts
import com.tivimax.player.ui.tv.guide.TvPlayerIntent
import com.tivimax.player.ui.tv.guide.TvPlayerLayer
import com.tivimax.player.ui.tv.guide.TvPlayerPanelState
import com.tivimax.player.ui.tv.guide.TvPlayerTopLine
import com.tivimax.player.ui.tv.guide.TvProgramInfoPanel
import com.tivimax.player.ui.tv.guide.TvQuickMenu
import com.tivimax.player.ui.tv.guide.TvRemoteAction
import com.tivimax.player.ui.tv.guide.TvChannelUi
import com.tivimax.player.ui.tv.guide.TvScheduleRowUi
import com.tivimax.player.ui.tv.guide.TvSideMenu
import com.tivimax.player.util.UserMessages
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

private const val PANEL_TIMEOUT_MS = 6_000L
private const val ZAP_INFO_MS = 3_500L
private val SleepOptionsMinutes = listOf(15, 30, 45, 60, 90, 120)

/** Kanal listesinden seçilen kanalın nereye gideceği (çoklu ekranda ikinci pencere de seçilebilir). */
private enum class ChannelTarget { MAIN, SECOND_SCREEN }

/**
 * TV'de tam ekran canlı yayın. Panel yokken OK bilgi, Menü hızlı menü, Geri TV rehberi açar;
 * öteki tuşlar kullanıcının kumanda düzenine göre çalışır (bkz. [TvPlayerPanelState]).
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(FlowPreview::class)
@Composable
internal fun TvPlayerOverlay(
    viewModel: MainViewModel,
    channel: LiveStream,
    onCloseFullScreen: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    videoHost: TvVideoHostState? = null,
    guideChannels: List<LiveStream> = emptyList(),
    guideChannelItems: List<TvChannelUi> = emptyList()
) {
    val playerManager = viewModel.playerManager
    val showsPause by playerManager.showsPause.collectAsState()
    val isBuffering by playerManager.isBuffering.collectAsState()
    val aspectRatio by playerManager.aspectRatio.collectAsState()
    val videoQuality by viewModel.videoQuality.collectAsState()
    val videoHeights by playerManager.videoHeights.collectAsState()
    val diagnostics by playerManager.streamDiagnostics.collectAsState()
    val audioTracks by playerManager.audioTracks.collectAsState()
    val subtitleTracks by playerManager.subtitleTracks.collectAsState()
    val sleepSeconds by playerManager.sleepTimerSeconds.collectAsState()
    val playerError by playerManager.errorMessage.collectAsState()
    val reconnectStatus by playerManager.reconnectStatus.collectAsState()
    val isDualView by playerManager.isDualViewActive.collectAsState()
    val isPrimaryAudio by playerManager.isPrimaryAudioActive.collectAsState()
    val isSwapped by playerManager.isScreensSwapped.collectAsState()
    val secondTitle by playerManager.secondaryChannelTitle.collectAsState()
    val isSecondBuffering by playerManager.secondaryIsBuffering.collectAsState()
    val secondError by playerManager.secondaryErrorMessage.collectAsState()

    val preview by viewModel.activePreviewChannel.collectAsState()
    val active = preview ?: channel
    val channels = rememberTvChannels(viewModel)
    // Kilit ve liste satırları yalnız rehberde çalışır; hep sonda olduklarından çıkarılınca sıra bozulmaz
    val allGroups = rememberTvGroups(viewModel)
    val groupList = remember(allGroups) { allGroups.copy(groups = allGroups.groups.filter { it.isChannelGroup() }) }
    val favoriteIds by viewModel.favoriteLiveIds.collectAsState()
    val recents by viewModel.recentChannels.collectAsState()
    val ownGroups by viewModel.liveChannelGroups.collectAsState()
    val subtitleDelayMs by viewModel.subtitleDelayMs.collectAsState()
    val epgPrograms by viewModel.epgProgramsMap.collectAsState()
    val epgSummaries by viewModel.epgSummaryMap.collectAsState()
    val pastPrograms by viewModel.pastProgramsMap.collectAsState()
    val reminders by viewModel.programReminders.collectAsState()
    val zapperNumber by viewModel.zapperNumber.collectAsState()
    val isZapperActive by viewModel.isZapperActive.collectAsState()
    val zapperMatch by viewModel.zapperMatchedChannel.collectAsState()

    val isLightMode by viewModel.lightMode.collectAsState()
    val remoteMap by viewModel.tvRemoteMap.collectAsState()
    val state = remember { TvPlayerPanelState() }
    SideEffect { state.remote = remoteMap }
    val programSource = remember(viewModel) { TvProgramSource(viewModel) }
    val channelListState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    var interactionTick by remember { mutableLongStateOf(0L) }
    var zapInfoTick by remember { mutableLongStateOf(1L) }
    var isZapInfoVisible by remember { mutableStateOf(true) }
    var options by remember { mutableStateOf<(() -> TvMenu)?>(null) }
    var channelTarget by remember { mutableStateOf(ChannelTarget.MAIN) }
    var secondChannel by remember { mutableStateOf<LiveStream?>(null) }
    var groupDialogChannel by remember { mutableStateOf<LiveStream?>(null) }

    // Liste her açılışta baştan dönüştürülmez; rehberin hazır listesi aynıysa o kullanılır
    val channelItems = remember(channels, favoriteIds, guideChannelItems) {
        lazy(LazyThreadSafetyMode.NONE) {
            if (guideChannels == channels) guideChannelItems else channels.map { it.toChannelUi(favoriteIds) }
        }
    }

    TvScreenEffects(viewModel, active.streamId)

    LaunchedEffect(Unit) {
        while (true) {
            nowSec = System.currentTimeMillis() / 1000L
            delay(10_000L)
        }
    }
    // Açılışta ve odağı alan hatırlatma kartı kapanınca kumanda oynatıcıya verilir
    val reminder by viewModel.inAppReminder.collectAsState()
    var isFirstFocus by remember { mutableStateOf(true) }
    LaunchedEffect(reminder == null) {
        val isReturn = !isFirstFocus
        isFirstFocus = false
        if (isReturn && reminder != null) return@LaunchedEffect
        repeat(5) {
            delay(40L)
            if (focusRequester.requestFocusSafely()) return@LaunchedEffect
        }
    }

    // Kanal değişince bilgi satırı kısa süre görünür
    LaunchedEffect(zapInfoTick, active.streamId) {
        isZapInfoVisible = true
        delay(ZAP_INFO_MS)
        isZapInfoVisible = false
    }
    // Bilgi paneli ve hızlı menü, kumandaya dokunulmayınca kapanır
    val controlsTimeout by viewModel.controlsTimeout.collectAsState()
    LaunchedEffect(state.layer, interactionTick, controlsTimeout) {
        if (state.layer == TvPlayerLayer.INFO || state.layer == TvPlayerLayer.QUICK_MENU) {
            delay(controlsTimeout.scale(PANEL_TIMEOUT_MS))
            state.close()
        }
    }
    LaunchedEffect(state.layer, isZapInfoVisible) {
        while (state.layer == TvPlayerLayer.INFO || isZapInfoVisible) {
            playerManager.updateDiagnostics()
            delay(1000L)
        }
    }

    // Grup değişince liste kısalmış olabilir
    LaunchedEffect(channels.size, state.layer) {
        if (state.channelIndex > channels.lastIndex) state.channelIndex = 0
    }

    val focusedChannel = if (state.layer == TvPlayerLayer.CHANNELS) channels.getOrNull(state.channelIndex) else null
    // Uzun süre aynı kanalda kalınca bilgi biter; 5 dakikada bir bakılır, süresi geçmediyse istek çıkmaz
    LaunchedEffect(active.streamId, nowSec / 300L) {
        delay(300L) // Tuş basılı tutulup kanal gezilirken her kanal için istek gitmesin
        viewModel.loadEpgSummariesBatch(listOf(active.streamId))
    }
    LaunchedEffect(channelListState, channels) {
        snapshotFlow { channelListState.layoutInfo.visibleItemsInfo.mapNotNull { channels.getOrNull(it.index)?.streamId } }
            .distinctUntilChanged()
            .debounce(150L)
            .collect { ids -> if (ids.isNotEmpty()) viewModel.loadEpgSummariesBatch(ids) }
    }
    LaunchedEffect(focusedChannel?.streamId) {
        val target = focusedChannel ?: return@LaunchedEffect
        delay(250L)
        if (target.tvArchive == 1) viewModel.loadPastPrograms(listOf(target.streamId), System.currentTimeMillis() - 4 * 3600_000L)
    }

    fun currentBlock(target: LiveStream): GuideBlock? = programSource.current(target, nowSec)

    /** Listedeki kanalın akışı: arşivi olan son saatlerden başlayarak bildiğimiz bütün programlar. */
    val schedule: List<GuideProgram> = remember(focusedChannel, epgPrograms, pastPrograms, reminders, nowSec / 60L) {
        focusedChannel?.let { programSource.programs(it, nowSec) }.orEmpty()
            .filter { it.isTimeKnown && (it.endSec > nowSec || it.hasArchive) }
            .sortedBy { it.startSec }
    }
    val currentScheduleIndex = schedule.indexOfFirst { nowSec in it.startSec until it.endSec }.coerceAtLeast(0)

    fun showZapInfo() { zapInfoTick++ }

    fun zap(delta: Int) {
        state.close()
        val index = channels.indexOfFirst { it.streamId == active.streamId }
        if (index >= 0 && channels.size > 1) {
            viewModel.tvGuidePreviewChannel(channels[Math.floorMod(index + delta, channels.size)])
        } else if (delta > 0) {
            viewModel.zapNextChannel(active.streamId)
        } else {
            viewModel.zapPreviousChannel(active.streamId)
        }
        showZapInfo()
    }

    fun playPreviousChannel() {
        state.close()
        val previous = recents.firstOrNull { it.streamId != active.streamId }
        if (previous == null) UserMessages.show("Henüz önceki kanal yok")
        else viewModel.tvGuidePreviewChannel(previous)
        showZapInfo()
    }

    fun closeDualView() {
        playerManager.closeDualView()
        secondChannel = null
    }

    fun openGuide() {
        if (isDualView) closeDualView()
        onCloseFullScreen()
    }

    fun leaveTo(action: () -> Unit) {
        if (isDualView) closeDualView()
        state.close()
        action()
    }

    /** [menu] her çizimde yeniden kurulur; işaretli seçenek anında güncellenir. */
    fun openOptions(selectedIndex: Int = 0, menu: () -> TvMenu) {
        options = menu
        state.showOptions(selectedIndex)
    }

    fun option(
        key: String,
        label: String,
        icon: ImageVector? = null,
        isSelected: Boolean = false,
        closes: Boolean = true,
        run: () -> Unit
    ) = TvMenuAction(TvMenuItemUi(key, label, icon, isSelected)) {
        if (closes) state.closeOptions()
        run()
    }

    fun openAudioOptions() = openOptions(audioTracks.indexOfFirst { it.isSelected }) {
        TvMenu("Ses", if (audioTracks.isEmpty()) "Bu yayında başka ses yok" else "Ses dili seç", audioTracks.mapIndexed { index, track ->
            option("audio_$index", track.name, isSelected = track.isSelected, closes = false) {
                playerManager.selectTrack(track, C.TRACK_TYPE_AUDIO)
            }
        })
    }

    fun openSubtitleDelayOptions() = openOptions((subtitleDelayMs / 500L).toInt()) {
        TvMenu("Altyazı gecikmesi", "Altyazı sesten önce geliyorsa artır", (0L..5000L step 500L).map { ms ->
            val label = if (ms == 0L) "Gecikme yok" else "+${ms / 1000},${(ms % 1000) / 100} sn"
            option("delay_$ms", label, isSelected = subtitleDelayMs / 500L * 500L == ms, closes = false) {
                viewModel.setSubtitleDelayMs(ms)
            }
        })
    }

    fun openSubtitleOptions() = openOptions(subtitleTracks.indexOfFirst { it.isSelected } + 1) {
        val hasSelection = subtitleTracks.any { it.isSelected }
        TvMenu("Altyazı", "Altyazı seç", buildList {
            add(option("sub_off", "Kapalı", isSelected = !hasSelection, closes = false) { playerManager.disableSubtitles() })
            subtitleTracks.forEachIndexed { index, track ->
                add(option("sub_$index", track.name, isSelected = track.isSelected, closes = false) {
                    playerManager.selectTrack(track, C.TRACK_TYPE_TEXT)
                })
            }
            if (hasSelection) add(option("sub_delay", "Altyazı gecikmesi", Icons.Default.Timer, closes = false) { openSubtitleDelayOptions() })
        })
    }

    fun openAspectOptions() {
        val modes = listOf(
            AspectRatioMode.FIT to "Orijinal",
            AspectRatioMode.FILL to "Doldur",
            AspectRatioMode.ZOOM to "Yakınlaştır",
            AspectRatioMode.RATIO_16_9 to "16:9",
            AspectRatioMode.RATIO_4_3 to "4:3"
        )
        openOptions(modes.indexOfFirst { it.first == aspectRatio }) {
            TvMenu("Görüntü boyutu", "", modes.map { (mode, label) ->
                option("aspect_$label", label, isSelected = mode == aspectRatio, closes = false) { playerManager.setAspectRatio(mode) }
            })
        }
    }

    fun openQualityOptions() = openOptions(videoQuality.ordinal) {
        val note = if (VideoQuality.hasSingleQuality(videoHeights)) "Bu yayında tek kalite var"
        else "Düşük kalite daha az takılır"
        TvMenu("Görüntü kalitesi", note, VideoQuality.entries.map { quality ->
            option("quality_${quality.name}", quality.label, isSelected = quality == videoQuality, closes = false) {
                viewModel.setVideoQuality(quality)
            }
        })
    }

    fun openSleepOptions() = openOptions {
        val remaining = sleepSeconds
        TvMenu("Uyku zamanlayıcı", remaining?.let { "Yayın ${(it + 59) / 60} dk sonra durur" } ?: "Kapalı", buildList {
            if (remaining != null) add(option("sleep_off", "Zamanlayıcıyı kapat") { playerManager.cancelSleepTimer() })
            SleepOptionsMinutes.forEach { minutes ->
                add(option("sleep_$minutes", "$minutes dk sonra") {
                    playerManager.setSleepTimer(minutes)
                    UserMessages.show("Yayın $minutes dk sonra duracak")
                })
            }
        })
    }

    fun openChannels(target: ChannelTarget) {
        channelTarget = target
        state.showChannels(channels.indexOfFirst { it.streamId == active.streamId })
    }

    fun openDualOptions() = openOptions {
        val isMainSelected = isPrimaryAudio
        TvMenu("Çoklu ekran", if (isMainSelected) active.name else secondTitle, listOfNotNull(
            if (secondError == null) null else option("dual_retry", "İkinci ekranı tekrar dene", Icons.Default.Refresh) {
                playerManager.retrySecondary()
            },
            option("dual_change", "Kanalı değiştir", Icons.Default.Tv) {
                openChannels(if (isMainSelected) ChannelTarget.MAIN else ChannelTarget.SECOND_SCREEN)
            },
            option("dual_full", "Tam ekran yap", Icons.Default.Fullscreen) {
                val selected = if (isMainSelected) null else secondChannel
                closeDualView()
                state.close()
                if (selected != null) viewModel.previewChannel(selected)
            },
            option("dual_swap", "Yerlerini değiştir", Icons.Default.SwapHoriz) { playerManager.swapDualViewScreens() },
            option("dual_remove", "Bu ekranı kaldır", Icons.Default.RemoveFromQueue) {
                val remaining = if (isMainSelected) secondChannel else null
                closeDualView()
                state.close()
                if (remaining != null) viewModel.previewChannel(remaining)
            }
        ))
    }

    fun openChannelOptions(target: LiveStream) {
        val isFavorite = target.streamId.toString() in favoriteIds
        openOptions {
            TvMenu(target.name, "Kanal seçenekleri", listOfNotNull(
                option("favorite", if (isFavorite) "Favorilerden çıkar" else "Favorilere ekle",
                    if (isFavorite) Icons.Default.StarBorder else Icons.Default.Star) {
                    viewModel.toggleFavoriteLive(target.streamId.toString())
                },
                option("group", "Gruba ekle", Icons.Default.CreateNewFolder) { groupDialogChannel = target },
                // Oynayan kanal ikinci kez açılmaz; tek bağlantılı abonelikte iki yayın birbirini düşürür
                if (isLightMode || target.streamId == active.streamId) null else option("second", "İkinci ekranda aç", Icons.Default.AddToQueue) {
                    secondChannel = target
                    state.close()
                    viewModel.startDualView(target)
                }
            ))
        }
    }

    val isActiveFavorite = active.streamId.toString() in favoriteIds
    val quickActions: List<TvMenuAction> = buildList {
        fun quick(key: String, label: String, icon: ImageVector, isSelected: Boolean = false, run: () -> Unit) {
            add(TvMenuAction(TvMenuItemUi(key, label, icon, isSelected), run))
        }
        quick("search", "Ara", Icons.Default.Search) { leaveTo { viewModel.navigateTo(Screen.Search) } }
        quick("channels", "Kanal listesi", Icons.AutoMirrored.Filled.FormatListBulleted) { openChannels(ChannelTarget.MAIN) }
        if (!isLightMode) quick("dual", "Çoklu ekran", Icons.Default.GridView) {
            if (isDualView) openDualOptions() else openChannels(ChannelTarget.SECOND_SCREEN)
        }
        quick("pause", if (showsPause) "Duraklat" else "Oynat", if (showsPause) Icons.Default.Pause else Icons.Default.PlayArrow) {
            playerManager.togglePlayPause()
        }
        quick("audio", "Ses", Icons.Default.Audiotrack) { openAudioOptions() }
        quick("subtitle", "Altyazı", Icons.Default.ClosedCaption) { openSubtitleOptions() }
        quick("aspect", "Görüntü boyutu", Icons.Default.AspectRatio) { openAspectOptions() }
        quick("quality", "Görüntü kalitesi", Icons.Default.Hd) { openQualityOptions() }
        quick("sleep", "Uyku zamanlayıcı", Icons.Default.Bedtime, isSelected = sleepSeconds != null) { openSleepOptions() }
        quick("favorite", if (isActiveFavorite) "Favorilerden çıkar" else "Favorilere ekle",
            if (isActiveFavorite) Icons.Default.Star else Icons.Default.StarBorder, isSelected = isActiveFavorite) {
            viewModel.toggleFavoriteLive(active.streamId.toString())
        }
        if (onOpenSettings != null) quick("settings", "Ayarlar", Icons.Default.Settings) { leaveTo(onOpenSettings) }
    }

    val cardChannels = recents.filter { it.streamId != active.streamId }.take(12)
    // Kartlar yalnız bilgi paneli açıkken hazırlanır; kanal değiştirirken on iki kanalın programı aranmaz
    val cardActions: List<Pair<TvInfoCardUi, () -> Unit>> = if (state.layer != TvPlayerLayer.INFO) emptyList() else buildList {
        add(TvInfoCardUi("guide", "TV rehberi", icon = Icons.Default.CalendarViewDay) to { openGuide() })
        add(TvInfoCardUi("history", "Geçmiş", icon = Icons.Default.History) to {
            selectTvGroup(viewModel, "recents")
            channelTarget = ChannelTarget.MAIN
            state.showChannels(0)
        })
        cardChannels.forEach { recent ->
            val program = currentBlock(recent)?.toProgramUi(nowSec)
            add(
                TvInfoCardUi(
                    key = "recent_${recent.streamId}",
                    title = recent.name,
                    subtitle = program?.title.orEmpty(),
                    logo = recent.streamIcon,
                    progress = program?.progress
                ) to {
                    state.close()
                    viewModel.previewChannel(recent)
                    showZapInfo()
                }
            )
        }
    }

    fun selectChannel(target: LiveStream) {
        if (channelTarget == ChannelTarget.SECOND_SCREEN) {
            channelTarget = ChannelTarget.MAIN
            if (target.streamId == active.streamId) {
                UserMessages.show("Bu kanal zaten açık, başka bir kanal seç")
                channelTarget = ChannelTarget.SECOND_SCREEN
                return
            }
            secondChannel = target
            viewModel.startDualView(target)
        } else if (isDualView && target.streamId == secondChannel?.streamId) {
            UserMessages.show("Bu kanal zaten açık, başka bir kanal seç")
            return
        } else if (target.streamId != active.streamId) {
            viewModel.previewChannel(target)
        } else {
            // Durdurulmuş ya da kapanmış yayın aynı kanal seçilince yeniden başlar
            playerManager.play()
        }
        state.close()
        showZapInfo()
    }

    fun selectScheduled(program: GuideProgram) {
        val target = focusedChannel ?: return
        val original = programSource.original(target, program)
        when {
            original == null || nowSec in program.startSec until program.endSec -> selectChannel(target)
            program.hasArchive -> viewModel.playCatchup(target, original)
            else -> viewModel.toggleProgramReminder(target, original)
        }
    }

    fun runRemoteAction(action: TvRemoteAction) {
        when (action) {
            TvRemoteAction.PLAY_PAUSE -> playerManager.togglePlayPause()
            TvRemoteAction.AUDIO -> openAudioOptions()
            TvRemoteAction.SUBTITLE -> openSubtitleOptions()
            TvRemoteAction.ASPECT -> openAspectOptions()
            TvRemoteAction.SLEEP -> openSleepOptions()
            TvRemoteAction.FAVORITE -> {
                viewModel.toggleFavoriteLive(active.streamId.toString())
                UserMessages.show(if (isActiveFavorite) "Favorilerden çıkarıldı" else "Favorilere eklendi")
            }
            else -> Unit
        }
    }

    fun handle(intent: TvPlayerIntent) {
        when (intent) {
            TvPlayerIntent.ChannelUp -> zap(1)
            TvPlayerIntent.ChannelDown -> zap(-1)
            TvPlayerIntent.PreviousChannel -> playPreviousChannel()
            TvPlayerIntent.OpenGuide -> openGuide()
            TvPlayerIntent.OpenSearch -> leaveTo { viewModel.navigateTo(Screen.Search) }
            TvPlayerIntent.ChannelsOpened -> channelTarget = ChannelTarget.MAIN
            is TvPlayerIntent.RunAction -> runRemoteAction(intent.action)
            is TvPlayerIntent.CardSelected -> cardActions.getOrNull(intent.index)?.second?.invoke()
            is TvPlayerIntent.QuickSelected -> quickActions.getOrNull(intent.index)?.run?.invoke()
            is TvPlayerIntent.ChannelSelected -> channels.getOrNull(intent.index)?.let { selectChannel(it) }
            is TvPlayerIntent.ChannelMenu -> channels.getOrNull(intent.index)?.let { openChannelOptions(it) }
            is TvPlayerIntent.ProgramSelected -> schedule.getOrNull(intent.index)?.let { selectScheduled(it) }
            is TvPlayerIntent.GroupSelected -> groupList.groups.getOrNull(intent.index)?.let { group ->
                if (group.isChannelGroup()) {
                    // Açık olan gruba dönülüyorsa kanal listesi bırakıldığı satırda kalır
                    val row = if (intent.index == groupList.selectedIndex) state.channelIndex else 0
                    selectTvGroup(viewModel, group.id)
                    state.showChannels(row)
                } else {
                    openGuide()
                }
            }
            is TvPlayerIntent.OptionSelected -> options?.invoke()?.actions?.getOrNull(intent.index)?.run?.invoke()
        }
    }

    fun press(key: TvKey, isLong: Boolean) {
        interactionTick++
        if (viewModel.isZapperActive.value) {
            if (key == TvKey.OK) return viewModel.executeZapperSwitch()
            if (key == TvKey.BACK) return viewModel.dismissZapper()
        }
        if (state.layer == TvPlayerLayer.NONE) {
            // G-046: Hata mesajı varken OK kanalı yeniden açar
            if (key == TvKey.OK && !isLong && playerError != null) {
                // retryLiveChannel oynatıcıyı baştan kurar ve çoklu ekranı kapatır
                return if (isDualView) playerManager.retryCurrent() else viewModel.retryLiveChannel(active)
            }
            if (isDualView) {
                when (key) {
                    TvKey.LEFT, TvKey.RIGHT -> return playerManager.switchDualViewAudioFocus((key == TvKey.LEFT) != isSwapped)
                    TvKey.OK, TvKey.MENU -> return openDualOptions()
                    TvKey.BACK -> return closeDualView()
                    else -> Unit
                }
            }
        }
        val counts = TvPlayerCounts(
            cards = cardActions.size,
            quickItems = quickActions.size,
            channels = channels.size,
            playingChannelIndex = channels.indexOfFirst { it.streamId == active.streamId },
            programs = schedule.size,
            currentProgramIndex = currentScheduleIndex,
            groups = groupList.groups.size,
            selectedGroupIndex = groupList.selectedIndex,
            options = if (state.layer == TvPlayerLayer.OPTIONS) options?.invoke()?.actions?.size ?: 0 else 0,
            pageSize = (channelListState.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
        )
        state.onKey(key, isLong, counts)?.let { handle(it) }
    }

    val currentPress by rememberUpdatedState<(TvKey, Boolean) -> Unit> { key, isLong -> press(key, isLong) }
    val dispatcher = remember {
        TvKeyDispatcher(
            hasLongPress = { state.hasLongPress(it) },
            currentLayer = { state.layer },
            canRepeat = { state.canRepeat(it) },
            onPress = { key, isLong -> currentPress(key, isLong) }
        )
    }

    // Android 13 ve sonrasında Geri, tuş olayı yerine buradan gelir
    BackHandler(enabled = true) { currentPress(TvKey.BACK, false) }

    val activeBlock = remember(active, epgPrograms, epgSummaries, nowSec) { currentBlock(active) }
    val activeProgram = activeBlock.toProgramUi(nowSec)
    val isListOpen = state.layer == TvPlayerLayer.CHANNELS || state.layer == TvPlayerLayer.GROUPS
    val clock = remember(nowSec / 60L) { dateTimeText(nowSec) }

    // Görüntü dışarıda tutuluyorsa çoklu ekranda gizlenir, liste kapanınca tam ekrana döner
    if (videoHost != null) {
        SideEffect {
            videoHost.isPlayerVideoHidden = isDualView
            if (!isListOpen || isDualView) videoHost.playerSlot = null
        }
        DisposableEffect(videoHost) {
            onDispose {
                videoHost.isPlayerVideoHidden = false
                videoHost.playerSlot = null
            }
        }
    }
    val overlayBackground = if (isListOpen) JawColors.Background else Color.Black

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (videoHost != null) Modifier.tvVideoCutoutBackground(overlayBackground, videoHost)
                else Modifier.background(overlayBackground)
            )
            .tvKeyInput(viewModel, focusRequester, dispatcher)
    ) {
        if (isDualView) {
            DualViewSplitScreen(
                playerManager = playerManager,
                isPortrait = false,
                primaryTitle = active.name,
                secondaryTitle = secondTitle,
                isPrimaryAudioActive = isPrimaryAudio,
                isScreensSwapped = isSwapped,
                isPrimaryBuffering = isBuffering,
                isSecondaryBuffering = isSecondBuffering,
                aspectRatio = aspectRatio,
                onSwap = { playerManager.swapDualViewScreens() },
                onClose = { closeDualView() },
                onChangeSecondary = { openChannels(ChannelTarget.SECOND_SCREEN) },
                showControls = false
            )
        } else {
            Box(
                modifier = if (isListOpen) {
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(TvChannelsLayout.PreviewPadding)
                        .size(TvChannelsLayout.PreviewWidth, TvChannelsLayout.PreviewHeight)
                        .then(if (videoHost != null) Modifier.tvVideoSlot(videoHost) { videoHost.playerSlot = it } else Modifier)
                } else Modifier.fillMaxSize()
            ) {
                if (videoHost == null) TvLiveVideo(viewModel, isCompact = isListOpen)
                TvPlaybackStatus(
                    isBuffering = isBuffering,
                    reconnectStatus = reconnectStatus,
                    errorMessage = playerError,
                    isCompact = isListOpen,
                    canZapWithArrows = remoteMap.canZapWithArrows
                )
            }
        }

        if (isListOpen) {
            // Çoklu ekranda video küçülmez; liste yayının üstünü örter
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isDualView) Modifier.background(JawColors.Background.copy(alpha = 0.94f)) else Modifier)
            ) {
                if (state.layer == TvPlayerLayer.GROUPS) {
                    TvGroupsPanel(
                        groups = groupList.groups,
                        playlistName = groupList.playlistName,
                        playlistStartIndex = groupList.playlistStartIndex,
                        focusedIndex = state.groupIndex,
                        selectedIndex = groupList.selectedIndex,
                        onTap = { handle(TvPlayerIntent.GroupSelected(it)) },
                        onLongTap = {}
                    )
                }
                TvChannelsPanel(
                    title = if (channelTarget == ChannelTarget.SECOND_SCREEN) "İkinci ekran için kanal seç" else groupList.selectedName,
                    channels = channelItems.value,
                    playingChannelId = active.streamId,
                    focusedIndex = state.channelIndex,
                    focusedColumn = if (state.layer == TvPlayerLayer.GROUPS) -1 else state.channelColumn,
                    programFor = { index, item ->
                        remember(index, channels, epgPrograms[item.id], epgSummaries[item.id], nowSec) {
                            channels.getOrNull(index)?.let { currentBlock(it) }?.toProgramUi(nowSec)
                        }
                    },
                    channelListState = channelListState,
                    schedule = remember(schedule, nowSec / 60L) { scheduleRows(schedule, nowSec) },
                    focusedSchedule = state.programIndex,
                    currentSchedule = currentScheduleIndex,
                    detailProgram = schedule.getOrNull(if (state.channelColumn == 1) state.programIndex else currentScheduleIndex)
                        ?.let { GuideBlock(it.startSec, it.endSec, it) }?.toProgramUi(nowSec),
                    onChannelTap = { handle(TvPlayerIntent.ChannelSelected(it)) },
                    onChannelLongTap = { handle(TvPlayerIntent.ChannelMenu(it)) },
                    onScheduleTap = { handle(TvPlayerIntent.ProgramSelected(it)) },
                    modifier = Modifier.weight(1f),
                    showSchedule = state.layer == TvPlayerLayer.CHANNELS
                )
            }
        }

        val isInfoOpen = state.layer == TvPlayerLayer.INFO
        val isZapInfo = state.layer == TvPlayerLayer.NONE && isZapInfoVisible && !isDualView
        AnimatedVisibility(
            visible = isInfoOpen || isZapInfo || state.layer == TvPlayerLayer.QUICK_MENU,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            TvPlayerTopLine(groupName = groupList.selectedName, dateTimeText = clock)
        }
        AnimatedVisibility(
            visible = isInfoOpen || isZapInfo,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val next = remember(active, epgPrograms, nowSec / 60L) {
                programSource.programs(active, nowSec).filter { it.startSec > nowSec }.minByOrNull { it.startSec }
            }
            TvInfoPanel(
                channel = active.toChannelUi(favoriteIds),
                program = activeProgram,
                nextProgramText = next?.let { "Sonra ${hourText(it.startSec)} ${it.title}" }.orEmpty(),
                badges = listOf(
                    diagnostics.resolutionBadge.ifBlank { extractQualityBadges(active.name).firstOrNull().orEmpty() },
                    diagnostics.frameRateBadge,
                    diagnostics.audioCodecBadge,
                    diagnostics.bufferHealthSecs.let { if (it.isBlank()) "" else "Önbellek $it" }
                ).filter { it.isNotBlank() },
                cards = if (isInfoOpen) cardActions.map { it.first } else emptyList(),
                focusedCard = if (state.infoRow == 0) state.cardIndex else -1,
                quickItems = quickActions.map { it.item },
                focusedQuick = state.quickIndex,
                showQuickItems = isInfoOpen && state.infoRow == 1,
                onCardTap = { handle(TvPlayerIntent.CardSelected(it)) },
                onQuickTap = { handle(TvPlayerIntent.QuickSelected(it)) }
            )
        }
        AnimatedVisibility(
            visible = state.layer == TvPlayerLayer.QUICK_MENU,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            TvQuickMenu(
                items = quickActions.map { it.item },
                focusedIndex = state.quickIndex,
                onTap = { handle(TvPlayerIntent.QuickSelected(it)) }
            )
        }

        if (state.layer == TvPlayerLayer.PROGRAM_INFO) {
            TvProgramInfoPanel(active.name, activeProgram, modifier = Modifier.align(Alignment.CenterEnd))
        }
        if (state.layer == TvPlayerLayer.OPTIONS) {
            options?.invoke()?.let { menu ->
                TvSideMenu(
                    title = menu.title,
                    subtitle = menu.subtitle,
                    items = menu.actions.map { it.item },
                    focusedIndex = state.optionIndex,
                    onSelect = { handle(TvPlayerIntent.OptionSelected(it)) },
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }
        if (isZapperActive && zapperNumber.isNotBlank()) {
            TvNumberEntry(
                number = zapperNumber,
                channel = zapperMatch?.toChannelUi(favoriteIds),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 64.dp, end = 36.dp)
            )
        }
    }

    groupDialogChannel?.let { target ->
        AddToGroupDialog(
            channel = target,
            groups = ownGroups,
            onToggleGroup = { groupId -> viewModel.toggleChannelInLiveGroup(groupId, target.streamId) },
            onCreateGroup = { name -> viewModel.createLiveGroup(name, target.streamId) },
            onDismiss = { groupDialogChannel = null }
        )
    }
}

private fun scheduleRows(programs: List<GuideProgram>, nowSec: Long): List<TvScheduleRowUi> {
    var lastDay = ""
    return programs.map { program ->
        val day = dayText(program.startSec, nowSec)
        TvScheduleRowUi(
            key = "${program.startSec}",
            dayLabel = if (day != lastDay) day else "",
            timeText = hourText(program.startSec),
            title = program.title,
            isCurrent = nowSec in program.startSec until program.endSec,
            hasArchive = program.hasArchive,
            hasReminder = program.hasReminder
        ).also { lastDay = day }
    }
}

@Composable
private fun BoxScope.TvPlaybackStatus(
    isBuffering: Boolean,
    reconnectStatus: String?,
    errorMessage: String?,
    isCompact: Boolean,
    canZapWithArrows: Boolean
) {
    if (isBuffering) {
        CircularProgressIndicator(
            color = JawColors.Accent,
            trackColor = Color.White.copy(alpha = 0.14f),
            strokeWidth = 2.5.dp,
            modifier = Modifier
                .align(Alignment.Center)
                .size(if (isCompact) 28.dp else 48.dp)
        )
    }
    val message = reconnectStatus ?: errorMessage ?: return
    Column(
        modifier = Modifier
            .align(Alignment.Center)
            .padding(top = if (isCompact) 70.dp else 130.dp)
            .clip(JawShapes.Medium)
            .background(JawColors.OverlayPanel)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = message,
            color = JawColors.TextPrimary,
            fontSize = JawText.Body,
            fontWeight = FontWeight.SemiBold
        )
        if (reconnectStatus == null && !isCompact) {
            Text(
                text = if (canZapWithArrows) "OK: Tekrar dene   ▲▼: Kanal değiştir" else "OK: Tekrar dene",
                color = JawColors.TextSecondary,
                fontSize = JawText.Secondary
            )
        }
    }
}
