package com.tivimax.player.ui.tv

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tivimax.player.R
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawText

private const val VIEW_TAG = "TvGuide-preview"

/** Rehberin sol üstündeki küçük yayın. Odak almaz; tam ekrana geçişi rehber yönetir. */
@OptIn(UnstableApi::class)
@Composable
internal fun TvPreviewVideo(viewModel: MainViewModel, channelId: Int?, modifier: Modifier = Modifier) {
    val playerManager = viewModel.playerManager
    val playerInstanceVersion by playerManager.playerInstanceVersion.collectAsState()
    var playerView by remember { mutableStateOf<PlayerView?>(null) }

    LaunchedEffect(playerView, playerInstanceVersion, channelId) {
        playerView?.let { playerManager.attachView(it, isPrimary = false, tag = VIEW_TAG) }
    }

    Box(modifier = modifier.fillMaxSize()) {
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
                    playerView = this
                }
            },
            onRelease = { view ->
                if (playerView === view) playerView = null
                playerManager.detachView(view, tag = VIEW_TAG)
            },
            modifier = Modifier.fillMaxSize()
        )
        TvPreviewStatus(viewModel, hasChannel = channelId != null)
    }
}

@Composable
private fun TvPreviewStatus(viewModel: MainViewModel, hasChannel: Boolean) {
    val error by viewModel.playerManager.errorMessage.collectAsState()
    val isBuffering by viewModel.playerManager.isBuffering.collectAsState()
    val message = error
    if (message != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = message,
                color = JawColors.TextPrimary,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else if (hasChannel && isBuffering) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = JawColors.Accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
