package com.tivimax.player.ui.live.groups

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawIconButton
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

/**
 * G-081: "Sırala" kipi (Favoriler ve özel gruplar).
 * - TV: kanal OK ile seçilir, ▲/▼ ile taşınır, OK (ya da Geri) ile bırakılır. "Bitti" kipten çıkar.
 * - Telefon: her satırda yukarı/aşağı ok düğmeleri; "Bitti" kipten çıkar.
 * Sıra yalnız bu bileşenin yerel listesinde değişir (kaydırırken yeniden hesap yok); çıkışta bir kez kaydedilir.
 */
@Composable
fun ChannelReorderPane(
    title: String,
    categoryId: String,
    channels: List<LiveStream>,
    onSave: (String, List<Int>) -> Unit,
    onDone: () -> Unit,
    isCovered: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isTv = LocalIsTvDevice.current
    // Kip açıkken grup değişirse sıra, başladığı gruba kaydedilir.
    val targetCategory = remember { categoryId }
    var items by remember { mutableStateOf(channels.distinctBy { it.streamId }) }
    var movingId by remember { mutableStateOf<Int?>(null) }
    var isDirty by remember { mutableStateOf(false) }
    var isSaved by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val firstRowFocus = remember { FocusRequester() }
    val rowFocusRequesters = remember { HashMap<Int, FocusRequester>() }

    val latestItems by rememberUpdatedState(items)
    val latestDirty by rememberUpdatedState(isDirty)
    val latestOnSave by rememberUpdatedState(onSave)

    fun saveIfNeeded() {
        if (!isSaved && latestDirty) {
            isSaved = true
            latestOnSave(targetCategory, latestItems.map { it.streamId })
        }
    }

    fun finish() {
        movingId = null
        saveIfNeeded()
        onDone()
    }

    fun moveBy(streamId: Int, delta: Int) {
        val index = items.indexOfFirst { it.streamId == streamId }
        val moved = LiveGroups.move(items, index, delta)
        if (moved !== items) {
            items = moved
            isDirty = true
        }
    }

    // Kip başka bir yoldan kapanırsa (ekran değişimi vb.) değişiklik kaybolmasın.
    DisposableEffect(Unit) {
        onDispose { saveIfNeeded() }
    }

    BackHandler(enabled = true) {
        if (movingId != null) movingId = null else finish()
    }

    // Üstte açılan kart (hatırlatma) odağı alır; kapanınca kumanda listeye döner
    LaunchedEffect(isCovered) {
        if (isTv && !isCovered) {
            for (attempt in 0 until 3) {
                delay(60L)
                if (firstRowFocus.requestFocusSafely()) break
            }
        }
    }

    // TV'de taşınan satır görünür kalsın ve odak onda kalsın.
    LaunchedEffect(items, movingId) {
        val id = movingId ?: return@LaunchedEffect
        val index = items.indexOfFirst { it.streamId == id }
        if (index < 0) return@LaunchedEffect
        val firstVisible = listState.firstVisibleItemIndex
        val lastVisible = firstVisible + listState.layoutInfo.visibleItemsInfo.size - 1
        if (index <= firstVisible || index >= lastVisible) {
            runCatching { listState.scrollToItem((index - 2).coerceAtLeast(0)) }
        }
        rowFocusRequesters[id]?.requestFocusSafely()
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Sırala: $title",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.BodyProminent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isTv) {
                        if (movingId == null) "Taşımak istediğin kanalı seç" else "Yukarı/aşağı ile taşı, OK ile bırak"
                    } else {
                        "Okları kullanarak kanalların yerini değiştir"
                    },
                    color = JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            JawButton(
                text = "Bitti",
                onClick = { finish() },
                icon = Icons.Default.Check
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = if (isTv) 8.dp else 96.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            itemsIndexed(items, key = { _, ch -> "reorder_${ch.streamId}" }) { index, channel ->
                val requester = remember(channel.streamId) {
                    rowFocusRequesters.getOrPut(channel.streamId) { FocusRequester() }
                }
                ReorderRow(
                    position = index + 1,
                    channel = channel,
                    isTv = isTv,
                    isMoving = movingId == channel.streamId,
                    canMoveUp = index > 0,
                    canMoveDown = index < items.lastIndex,
                    modifier = Modifier
                        .then(if (index == 0) Modifier.focusRequester(firstRowFocus) else Modifier)
                        .focusRequester(requester),
                    onSelect = {
                        movingId = if (movingId == channel.streamId) null else channel.streamId
                    },
                    onMove = { delta -> moveBy(channel.streamId, delta) }
                )
            }
        }
    }
}

@Composable
private fun ReorderRow(
    position: Int,
    channel: LiveStream,
    isTv: Boolean,
    isMoving: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    modifier: Modifier,
    onSelect: () -> Unit,
    onMove: (Int) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val latestMoving by rememberUpdatedState(isMoving)

    val keyModifier = if (isTv) {
        Modifier.onPreviewKeyEvent { event ->
            if (!latestMoving || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.nativeKeyEvent.keyCode) {
                AndroidKeyEvent.KEYCODE_DPAD_UP -> { onMove(-1); true }
                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { onMove(1); true }
                // Taşırken yana kaçıp seçimi kaybetmesin
                AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> true
                else -> false
            }
        }
    } else {
        Modifier
    }

    Surface(
        shape = JawShapes.Small,
        color = when {
            isMoving -> JawColors.Accent.copy(alpha = 0.18f)
            isFocused -> JawColors.SurfaceVariant
            else -> JawColors.SurfaceElevated
        },
        border = if (isMoving && !isFocused) BorderStroke(1.dp, JawColors.Accent) else null,
        modifier = modifier
            .fillMaxWidth()
            .then(keyModifier)
            .then(
                if (isTv) {
                    Modifier.dpadFocusable(
                        shape = JawShapes.Small,
                        focusedBorderColor = JawColors.FocusBorder,
                        onClick = onSelect,
                        onFocusStateChange = { isFocused = it }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (isTv) 8.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = position.toString(),
                color = if (isMoving) JawColors.Accent else JawColors.TextMuted,
                fontSize = JawText.Caption,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 22.dp)
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(JawShapes.Small)
                    .background(JawColors.SurfaceAccent.copy(alpha = 0.7f))
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                AsyncShimmerImage(
                    model = channel.streamIcon,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    placeholderIcon = Icons.Default.Tv,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = channel.name,
                color = JawColors.TextPrimary,
                fontSize = JawText.Body,
                fontWeight = if (isMoving) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isTv) {
                if (isMoving) {
                    Icon(
                        imageVector = Icons.Default.SwapVert,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                JawIconButton(
                    icon = Icons.Default.ArrowUpward,
                    contentDescription = "Yukarı taşı",
                    onClick = { onMove(-1) },
                    enabled = canMoveUp
                )
                JawIconButton(
                    icon = Icons.Default.ArrowDownward,
                    contentDescription = "Aşağı taşı",
                    onClick = { onMove(1) },
                    enabled = canMoveDown
                )
            }
        }
    }
}
