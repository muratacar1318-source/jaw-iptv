package com.tivimax.player.ui.player

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.R
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.player.AspectRatioMode
import com.tivimax.player.player.TiviPlayerManager
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun DualViewSplitScreen(
    playerManager: TiviPlayerManager,
    isPortrait: Boolean,
    primaryTitle: String,
    secondaryTitle: String,
    isPrimaryAudioActive: Boolean,
    isScreensSwapped: Boolean,
    isPrimaryBuffering: Boolean,
    isSecondaryBuffering: Boolean,
    aspectRatio: AspectRatioMode,
    onSwap: () -> Unit,
    onClose: () -> Unit,
    onChangeSecondary: () -> Unit,
    // TV'de denetimler kumandayla açılan menüdedir; üst şerit gösterilmez
    showControls: Boolean = true
) {
    val firstIsPrimary = !isScreensSwapped

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (isPortrait) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Birinci Pencere (Üst)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    key(firstIsPrimary) {
                        DualViewSingleWindow(
                            playerManager = playerManager,
                            isPrimary = firstIsPrimary,
                            title = if (firstIsPrimary) primaryTitle else secondaryTitle,
                            hasAudio = if (firstIsPrimary) isPrimaryAudioActive else !isPrimaryAudioActive,
                            isBuffering = if (firstIsPrimary) isPrimaryBuffering else isSecondaryBuffering,
                            aspectRatio = aspectRatio,
                            onFocusAudio = {
                                playerManager.switchDualViewAudioFocus(primaryActive = firstIsPrimary)
                            }
                        )
                    }
                }

                // 1dp ince bölme çizgisi
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(JawColors.Hairline)
                )

                // İkinci Pencere (Alt)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    key(!firstIsPrimary) {
                        DualViewSingleWindow(
                            playerManager = playerManager,
                            isPrimary = !firstIsPrimary,
                            title = if (!firstIsPrimary) primaryTitle else secondaryTitle,
                            hasAudio = if (!firstIsPrimary) isPrimaryAudioActive else !isPrimaryAudioActive,
                            isBuffering = if (!firstIsPrimary) isPrimaryBuffering else isSecondaryBuffering,
                            aspectRatio = aspectRatio,
                            onFocusAudio = {
                                playerManager.switchDualViewAudioFocus(primaryActive = !firstIsPrimary)
                            }
                        )
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxSize()) {
                // Birinci Pencere (Sol)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    key(firstIsPrimary) {
                        DualViewSingleWindow(
                            playerManager = playerManager,
                            isPrimary = firstIsPrimary,
                            title = if (firstIsPrimary) primaryTitle else secondaryTitle,
                            hasAudio = if (firstIsPrimary) isPrimaryAudioActive else !isPrimaryAudioActive,
                            isBuffering = if (firstIsPrimary) isPrimaryBuffering else isSecondaryBuffering,
                            aspectRatio = aspectRatio,
                            onFocusAudio = {
                                playerManager.switchDualViewAudioFocus(primaryActive = firstIsPrimary)
                            }
                        )
                    }
                }

                // 1dp ince bölme çizgisi
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(JawColors.Hairline)
                )

                // İkinci Pencere (Sağ)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    key(!firstIsPrimary) {
                        DualViewSingleWindow(
                            playerManager = playerManager,
                            isPrimary = !firstIsPrimary,
                            title = if (!firstIsPrimary) primaryTitle else secondaryTitle,
                            hasAudio = if (!firstIsPrimary) isPrimaryAudioActive else !isPrimaryAudioActive,
                            isBuffering = if (!firstIsPrimary) isPrimaryBuffering else isSecondaryBuffering,
                            aspectRatio = aspectRatio,
                            onFocusAudio = {
                                playerManager.switchDualViewAudioFocus(primaryActive = !firstIsPrimary)
                            }
                        )
                    }
                }
            }
        }

        if (!showControls) return@Box

        // Üst Orta Minimal Çift Ekran Kontrol Şeridi (Sakin yayın çubuğu)
        Surface(
            shape = JawShapes.Small,
            color = JawColors.OverlayPanel.copy(alpha = 0.88f),
            border = BorderStroke(0.5.dp, JawColors.Border),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .padding(top = 10.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(JawColors.Live)
                )

                Text(
                    text = "Çift ekran",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.SemiBold
                )

                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(14.dp)
                        .background(JawColors.Hairline)
                )

                DualViewBarIconButton(
                    icon = Icons.Default.SwapHoriz,
                    contentDescription = "Ekranları değiştir",
                    tint = Color.White,
                    onClick = onSwap
                )

                DualViewBarIconButton(
                    icon = Icons.Default.Edit,
                    contentDescription = "2. kanalı değiştir",
                    tint = Color.White,
                    onClick = onChangeSecondary
                )

                DualViewBarIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Tek ekrana dön",
                    tint = JawColors.Danger,
                    focusedContainerColor = JawColors.Danger,
                    focusedTint = Color.White,
                    onClick = onClose
                )
            }
        }
    }
}

@Composable
private fun DualViewBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    focusedContainerColor: Color = JawColors.Accent,
    focusedTint: Color = JawColors.OnAccent
) {
    var isFocused by remember { mutableStateOf(false) }

    // Dokunma alanı 44dp, görünen daire 28dp
    Box(
        modifier = Modifier
            .size(44.dp)
            .dpadFocusable(
                shape = CircleShape,
                drawFocusBorder = false,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isFocused) focusedContainerColor else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isFocused) focusedTint else tint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun DualViewSingleWindow(
    playerManager: TiviPlayerManager,
    isPrimary: Boolean,
    title: String,
    hasAudio: Boolean,
    isBuffering: Boolean,
    aspectRatio: AspectRatioMode,
    onFocusAudio: () -> Unit
) {
    val playerInstanceVersion by playerManager.playerInstanceVersion.collectAsState()
    var localPlayerView by remember { mutableStateOf<PlayerView?>(null) }
    var isWindowFocused by remember { mutableStateOf(false) }
    val keepScreenAwake = rememberKeepScreenOn(playerManager)
    val primaryError by playerManager.errorMessage.collectAsState()
    val reconnectStatus by playerManager.reconnectStatus.collectAsState()
    val secondaryError by playerManager.secondaryErrorMessage.collectAsState()
    val error = if (isPrimary) primaryError.takeIf { reconnectStatus == null } else secondaryError

    LaunchedEffect(localPlayerView, isPrimary, playerInstanceVersion) {
        val view = localPlayerView ?: return@LaunchedEffect
        if (isPrimary) {
            playerManager.player ?: playerManager.initializePlayer(isLive = true)
            playerManager.attachView(view, isPrimary = true, tag = "DualViewSingleWindow-primary")
        } else {
            val targetPlayer = playerManager.secondaryExoPlayer
            if (view.player != targetPlayer) {
                view.player = targetPlayer
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .dpadFocusable(
                shape = RectangleShape,
                drawFocusBorder = false,
                onClick = {
                    when {
                        error == null -> onFocusAudio()
                        isPrimary -> playerManager.retryCurrent()
                        else -> playerManager.retrySecondary()
                    }
                },
                onFocusStateChange = { isWindowFocused = it }
            )
            .then(
                when {
                    isWindowFocused -> Modifier.border(2.dp, JawColors.Accent)
                    hasAudio -> Modifier.border(1.5.dp, JawColors.Accent.copy(alpha = 0.85f))
                    else -> Modifier
                }
            )
    ) {
        AndroidView(
            factory = { ctx ->
                val view = LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView
                view.apply {
                    useController = false
                    keepScreenOn = keepScreenAwake
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    if (isPrimary) {
                        playerManager.player ?: playerManager.initializePlayer(isLive = true)
                        playerManager.attachView(this, isPrimary = true, tag = "DualViewSingleWindow-primary")
                    } else {
                        player = playerManager.secondaryExoPlayer
                    }
                    resizeMode = mapDualViewResizeMode(aspectRatio)
                }
                localPlayerView = view
                view
            },
            update = { playerView ->
                if (playerView.keepScreenOn != keepScreenAwake) playerView.keepScreenOn = keepScreenAwake
                if (!isPrimary) {
                    val targetPlayer = playerManager.secondaryExoPlayer
                    if (playerView.player != targetPlayer) {
                        playerView.player = targetPlayer
                    }
                }
                val targetResize = mapDualViewResizeMode(aspectRatio)
                if (playerView.resizeMode != targetResize) {
                    playerView.resizeMode = targetResize
                }
            },
            onRelease = { playerView ->
                if (localPlayerView === playerView) {
                    localPlayerView = null
                }
                if (isPrimary) {
                    playerManager.detachView(playerView, tag = "DualViewSingleWindow-primary")
                } else {
                    playerView.player = null
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Yükleniyor göstergesi
        if (isBuffering) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = JawColors.Accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        // Yalnız bu pencere açılamadı: mesaj pencerenin içinde kalır, öteki kanal izlenmeye devam eder
        error?.let { DualViewError(message = it, modifier = Modifier.align(Alignment.Center)) }

        // Minimal Köşe Aktif Ses ve Kanal Göstergesi (Tek sade koyu hap: hoparlör ikonu + kanal adı)
        Surface(
            shape = JawShapes.Small,
            color = JawColors.OverlayPanel.copy(alpha = 0.78f),
            border = BorderStroke(
                width = 0.5.dp,
                color = if (hasAudio) JawColors.Accent.copy(alpha = 0.65f) else JawColors.Border
            ),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (hasAudio) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = if (hasAudio) "Ses açık" else "Sessiz",
                    tint = if (hasAudio) JawColors.Accent else JawColors.TextMuted,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = title,
                    color = if (hasAudio) Color.White else JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    fontWeight = if (hasAudio) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp)
                )
            }
        }
    }
}

@Composable
private fun DualViewError(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 320.dp)
            .clip(JawShapes.Medium)
            .background(JawColors.OverlayPanel)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = message,
            color = JawColors.TextPrimary,
            fontSize = JawText.Secondary,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (LocalIsTvDevice.current) "Tekrar denemek için OK tuşuna bas" else "Tekrar denemek için dokun",
            color = JawColors.TextSecondary,
            fontSize = JawText.Caption,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(UnstableApi::class)
private fun mapDualViewResizeMode(aspectRatio: AspectRatioMode): Int = when (aspectRatio) {
    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
    AspectRatioMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
}

@Composable
fun DualViewChannelPicker(
    visible: Boolean,
    isPortrait: Boolean,
    liveStreams: List<LiveStream>,
    currentStreamId: Int,
    onChannelSelected: (LiveStream) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredChannels = remember(liveStreams, searchQuery, currentStreamId) {
        if (searchQuery.isBlank()) {
            liveStreams.filter { it.streamId != currentStreamId }
        } else {
            liveStreams.filter {
                it.streamId != currentStreamId && TurkishStringNormalizer.matches(it.name, searchQuery)
            }
        }
    }

    val closeFocusRequester = remember { FocusRequester() }

    if (visible) {
        BackHandler(enabled = true) {
            onDismiss()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            searchQuery = ""
            repeat(4) {
                delay(60)
                val ok = closeFocusRequester.requestFocusSafely()
                if (ok) return@LaunchedEffect
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Arka karartma (dokunmada kapatır; D-pad odak tuzağı oluşturmaz)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(JawColors.Scrim)
                    .pointerInput(onDismiss) {
                        detectTapGestures { onDismiss() }
                    }
            )

            // Sağ kenara yaslı tam yükseklik kanal seçici çekmecesi
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(if (isPortrait) 300.dp else 364.dp)
                    .background(JawColors.OverlayPanel)
                    .pointerInput(Unit) {
                        detectTapGestures { /* Çekmece içi dokunmayı yut */ }
                    }
            ) {
                // Sol 0.5dp ince ayırıcı çizgi
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(0.5.dp)
                        .background(JawColors.Hairline)
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .displayCutoutPadding()
                        // Klavye kanal listesinin altını örtmesin
                        .then(if (LocalIsTvDevice.current) Modifier else Modifier.imePadding())
                ) {
                    // Başlık satırı
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "İkinci kanalı seç",
                                color = Color.White,
                                fontSize = JawText.SectionTitle,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Çift ekran iki eşzamanlı bağlantı kullanır",
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        var isCloseFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (isCloseFocused) JawColors.Accent else Color.White.copy(alpha = 0.08f))
                                .focusRequester(closeFocusRequester)
                                .dpadFocusable(
                                    shape = CircleShape,
                                    drawFocusBorder = false,
                                    onClick = onDismiss,
                                    onFocusStateChange = { isCloseFocused = it }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Kapat",
                                tint = if (isCloseFocused) JawColors.OnAccent else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = JawColors.Hairline
                    )

                    // Sade Arama Alanı
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        OutlinedTextField(
                            keyboardOptions = tvKeyboardOptions(),
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .tvOpenKeyboardOnOk()
                                .fillMaxWidth(),
                            placeholder = {
                                Text(
                                    text = "Kanal ara...",
                                    color = JawColors.TextMuted,
                                    fontSize = JawText.Secondary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = JawColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    DualViewBarIconButton(
                                        icon = Icons.Default.Clear,
                                        contentDescription = "Temizle",
                                        tint = JawColors.TextSecondary,
                                        onClick = { searchQuery = "" }
                                    )
                                }
                            },
                            singleLine = true,
                            shape = JawShapes.Small,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = JawColors.Accent,
                                unfocusedBorderColor = JawColors.Border,
                                focusedContainerColor = JawColors.SurfaceVariant,
                                unfocusedContainerColor = JawColors.SurfaceVariant,
                                focusedTextColor = JawColors.TextPrimary,
                                unfocusedTextColor = JawColors.TextPrimary
                            )
                        )
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = JawColors.Hairline
                    )

                    // İnce 0.5dp çizgiyle ayrılmış Kanal Satırları
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        itemsIndexed(filteredChannels, key = { idx, ch -> "${ch.streamId}_$idx" }) { _, channel ->
                            var isItemFocused by remember { mutableStateOf(false) }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .background(if (isItemFocused) JawColors.Accent else Color.Transparent)
                                        .dpadFocusable(
                                            shape = RectangleShape,
                                            drawFocusBorder = false,
                                            onClick = { onChannelSelected(channel) },
                                            onFocusStateChange = { isItemFocused = it }
                                        )
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!channel.streamIcon.isNullOrBlank()) {
                                        AsyncImage(
                                            model = channel.streamIcon,
                                            contentDescription = channel.name,
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            contentScale = ContentScale.Fit
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.name,
                                            color = if (isItemFocused) JawColors.OnAccent else JawColors.TextPrimary,
                                            fontSize = JawText.Body,
                                            fontWeight = if (isItemFocused) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!channel.currentProgram.isNullOrBlank()) {
                                            Text(
                                                text = channel.currentProgram,
                                                color = if (isItemFocused) JawColors.OnAccent.copy(alpha = 0.78f) else JawColors.TextMuted,
                                                fontSize = JawText.Caption,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = JawColors.Hairline
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
