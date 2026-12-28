package com.tivimax.player.ui.main

import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawIconButton
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.LocalLightMode
import com.tivimax.player.ui.design.jawPanel
import com.tivimax.player.ui.vm.NewContent
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay
import java.util.Locale

/** Kart ancak kullanıcı bu kadar süre bir şeye basmayınca açılır; gezinirken önüne çıkmaz. */
private const val IDLE_BEFORE_SHOW_MS = 4_000L

/** Hiç dokunulmazsa kart bu süre sonra kendiliğinden kapanır. */
private const val AUTO_CLOSE_MS = 15_000

/** Kart tam açılırken basılan OK arkadaki ekrana aittir; kartta bir şey seçmez. */
private const val STRAY_OK_MS = 600L

private const val MAX_POSTERS = 12

/**
 * Güncellemeyle gelen yeni film ve dizileri alttan açılan küçük bir kartla gösterir. İzlerken, ayarlardayken ya da
 * başka bir pencere açıkken çıkmaz; aynı yenilikler bir kez gösterilir ve kart en sık yarım günde bir açılır.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewContentHost(viewModel: MainViewModel) {
    val controller = viewModel.newContent
    val pending by controller.pending.collectAsState()
    val visible by controller.visible.collectAsState()
    val screen by viewModel.currentScreen.collectAsState()
    val tab by viewModel.selectedHomeTab.collectAsState()
    val isFullscreen by viewModel.isVideoFullscreen.collectAsState()
    val reminder by viewModel.inAppReminder.collectAsState()
    val isSwitching by viewModel.isSwitchingPlaylist.collectAsState()
    val isChoosingProfile by viewModel.showProfileSelect.collectAsState()
    val syncState by viewModel.playlistSyncState.collectAsState()
    val update by viewModel.autoUpdateManager.updateInfo.collectAsState()
    val isPlaying by viewModel.playerManager.isPlaying.collectAsState()
    val isArranging by viewModel.isArrangingChannels.collectAsState()
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    val isTv = LocalIsTvDevice.current
    // Telefon ve tablette yayın sayfanın içinde de izlenir; TV'deki küçük önizleme ise hep oynar
    val isWatching = !isTv && isPlaying

    val isPlaceFree = screen is Screen.Home && !isFullscreen && reminder == null && !isSwitching && !isChoosingProfile
    val canOpen = isPlaceFree && tab != HomeTab.SETTINGS && !syncState.isSyncing && update == null && isWindowFocused &&
        !isWatching && !isArranging && !WindowInsets.isImeVisible

    LaunchedEffect(pending, canOpen) {
        val content = pending ?: return@LaunchedEffect
        if (!canOpen) return@LaunchedEffect
        while (true) {
            val idleMs = SystemClock.elapsedRealtime() - viewModel.lastUserActionMs
            if (idleMs >= IDLE_BEFORE_SHOW_MS) break
            delay(IDLE_BEFORE_SHOW_MS - idleMs)
        }
        controller.showIfDue(viewModel.playlistRepository.getActivePlaylistId(), content)
    }
    // Yayın tam ekran açıldı, hatırlatma geldi ya da ekran değişti: kart yol verir
    LaunchedEffect(isPlaceFree, visible) {
        if (!isPlaceFree && visible != null) controller.dismiss()
    }

    // Kapanış geçişinde de çizilebilsin diye son içerik tutulur
    var last by remember { mutableStateOf<NewContent?>(null) }
    LaunchedEffect(visible) { visible?.let { last = it } }
    val shown = visible ?: last

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = visible != null, enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f)))
                    .then(
                        // Telefonda kartın dışına dokunmak da kapatır
                        if (isTv) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { controller.dismiss() } }
                    )
            )
        }
        AnimatedVisibility(
            visible = visible != null,
            enter = slideInVertically(tween(280)) { it / 3 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(180)) { it / 4 } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            if (shown != null) NewContentCard(
                content = shown,
                isOpen = visible != null,
                onMovie = {
                    controller.dismiss()
                    viewModel.loadVodDetail(it)
                },
                onSeries = {
                    controller.dismiss()
                    viewModel.loadSeriesDetail(it)
                },
                onSeeAll = {
                    controller.dismiss()
                    if (shown.movies.isNotEmpty()) viewModel.openNewestMovies() else viewModel.openNewestSeries()
                },
                onDismiss = controller::dismiss
            )
        }
    }
}

internal fun newContentSummary(movieCount: Int, seriesCount: Int): String = when {
    movieCount > 0 && seriesCount > 0 -> "$movieCount film ve $seriesCount dizi eklendi"
    movieCount > 0 -> "$movieCount film eklendi"
    else -> "$seriesCount dizi eklendi"
}

/** Kartta filmler ve diziler dönüşümlü durur; biri çoksa öteki arkada kalmaz. */
internal fun <T> alternate(first: List<T>, second: List<T>, max: Int): List<T> = buildList {
    for (i in 0 until maxOf(first.size, second.size)) {
        if (size >= max) break
        first.getOrNull(i)?.let { add(it) }
        if (size < max) second.getOrNull(i)?.let { add(it) }
    }
}

private sealed interface NewItem {
    val key: String

    data class Movie(val stream: VodStream) : NewItem {
        override val key get() = "m${stream.streamId}"
    }

    data class Series(val stream: SeriesStream) : NewItem {
        override val key get() = "s${stream.seriesId}"
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NewContentCard(
    content: NewContent,
    isOpen: Boolean,
    onMovie: (VodStream) -> Unit,
    onSeries: (SeriesStream) -> Unit,
    onSeeAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTv = LocalIsTvDevice.current
    val isLightMode = LocalLightMode.current
    // Seçimden sonra açılan ekran odağı hemen alabilsin diye kart, kapanmayı beklemeden odağı serbest bırakır
    var isLeaving by remember { mutableStateOf(false) }
    val currentOpen by rememberUpdatedState(isOpen && !isLeaving)
    val leave: (() -> Unit) -> Unit = { action ->
        isLeaving = true
        action()
    }
    val currentDismiss by rememberUpdatedState { leave(onDismiss) }
    val closeFocus = remember { FocusRequester() }
    val openedAtMs = remember { SystemClock.elapsedRealtime() }
    // İlk tuş ya da dokunuşta kendiliğinden kapanma durur
    var isTouched by remember { mutableStateOf(false) }
    val timeLeft = remember { Animatable(1f) }
    val posters = remember(content) {
        alternate<NewItem>(content.movies.map { NewItem.Movie(it) }, content.series.map { NewItem.Series(it) }, MAX_POSTERS)
    }

    LaunchedEffect(Unit) {
        if (!isTv) return@LaunchedEffect
        repeat(8) {
            delay(50L)
            if (closeFocus.requestFocusSafely()) return@LaunchedEffect
        }
    }
    LaunchedEffect(isTouched) {
        if (isTouched) return@LaunchedEffect
        delay(AUTO_CLOSE_MS.toLong())
        currentDismiss()
    }
    LaunchedEffect(isTouched) {
        if (!isTouched && !isLightMode) timeLeft.animateTo(0f, tween(AUTO_CLOSE_MS, easing = LinearEasing))
    }
    BackHandler(enabled = isOpen) { currentDismiss() }

    Column(
        modifier = Modifier
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                val isDown = key.action == KeyEvent.ACTION_DOWN
                if (!currentOpen) return@onPreviewKeyEvent true
                if (key.keyCode == KeyEvent.KEYCODE_BACK) {
                    // Eski Android TV'lerde sistem ilk Geri'yi odağı almak için harcar; tuş burada karşılanır
                    if (isDown && key.repeatCount == 0) currentDismiss()
                    return@onPreviewKeyEvent isTv
                }
                val isConfirm = key.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || key.keyCode == KeyEvent.KEYCODE_ENTER
                if (isConfirm && SystemClock.elapsedRealtime() - openedAtMs < STRAY_OK_MS) return@onPreviewKeyEvent true
                if (isDown) isTouched = true
                false
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    awaitPointerEvent(PointerEventPass.Initial)
                    isTouched = true
                }
            }
            .navigationBarsPadding()
            .padding(horizontal = if (isTv) 48.dp else 12.dp, vertical = if (isTv) 28.dp else 12.dp)
            .widthIn(max = 780.dp)
            .fillMaxWidth()
            .jawPanel(JawShapes.Large)
            // Yön tuşları kartın dışına çıkmaz; kapanınca odak serbesttir
            .focusProperties { onExit = { if (currentOpen && !isLeaving) cancelFocusChange() } }
            .focusGroup()
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = if (isTv) 18.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(JawShapes.Pill).background(JawColors.SurfaceAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = JawColors.Accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Yeni eklenenler",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = newContentSummary(content.movies.size, content.series.size),
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    maxLines = 1
                )
            }
            if (!isTv) JawIconButton(icon = Icons.Default.Close, contentDescription = "Kapat", onClick = { currentDismiss() })
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(posters, key = { it.key }) { item ->
                Box(modifier = Modifier.width(if (isTv) 104.dp else 100.dp)) {
                    when (item) {
                        is NewItem.Movie -> MediaPosterCard(
                            imageUrl = item.stream.streamIcon,
                            title = item.stream.name,
                            subtitle = "Film",
                            rating = item.stream.rating ?: item.stream.rating5Based?.let { String.format(Locale.US, "%.1f", it * 2) },
                            onClick = { leave { onMovie(item.stream) } }
                        )
                        is NewItem.Series -> MediaPosterCard(
                            imageUrl = item.stream.cover,
                            title = item.stream.name,
                            subtitle = "Dizi",
                            rating = item.stream.rating ?: item.stream.rating5Based?.let { String.format(Locale.US, "%.1f", it * 2) },
                            onClick = { leave { onSeries(item.stream) } }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            JawButton(
                text = "Kapat",
                onClick = { currentDismiss() },
                variant = JawButtonVariant.SECONDARY,
                modifier = Modifier.focusRequester(closeFocus)
            )
            JawButton(text = "Tümünü gör", icon = Icons.Default.ChevronRight, onClick = { leave(onSeeAll) })
            if (!isTouched && !isLightMode) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    JawProgressBar(
                        progress = { timeLeft.value },
                        color = JawColors.Accent,
                        trackColor = JawColors.SurfaceVariant,
                        modifier = Modifier.width(72.dp).height(3.dp)
                    )
                }
            }
        }
    }
}
