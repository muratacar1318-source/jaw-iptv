package com.tivimax.player.ui.player.components

import android.view.ContextThemeWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.tivimax.player.R
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/**
 * Üst çubuktaki Chromecast düğmesi (Material MediaRouteButton). 48dp dokunma alanı, beyaz ikon.
 * Cast başlatılamazsa çağıran yer bunu hiç çizmez; burada da hata yutulur.
 */
@Composable
fun CastRouteButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(modifier = modifier.size(48.dp), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.size(48.dp),
            factory = { ctx ->
                val themed = ContextThemeWrapper(ctx, R.style.Theme_TiviMax_CastButton)
                MediaRouteButton(themed).also { button ->
                    try {
                        CastButtonFactory.setUpMediaRouteButton(context.applicationContext, button)
                    } catch (t: Throwable) {
                        android.util.Log.w("CastRouteButton", "Düğme hazırlanamadı", t)
                    }
                }
            }
        )
    }
}

/** Yansıtma sürerken oynatıcı yerine gösterilen sade "TV'de oynatılıyor" paneli. */
@Composable
fun CastPlayingPanel(
    deviceName: String,
    title: String,
    isLive: Boolean,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onNextChannel: () -> Unit,
    onPreviousChannel: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(JawColors.Background)
            .clickable(enabled = false) {}
    ) {
        PanelIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            description = "Geri",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .displayCutoutPadding()
                .padding(12.dp)
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .displayCutoutPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Cast,
                contentDescription = null,
                tint = JawColors.Accent,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = if (deviceName.isNotBlank()) "TV'de oynatılıyor — $deviceName" else "TV'de oynatılıyor",
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    color = JawColors.TextMuted,
                    fontSize = JawText.Secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (isLive) {
                    PanelIconButton(Icons.Default.KeyboardArrowDown, "Önceki kanal", onPreviousChannel)
                }
                PanelIconButton(
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    description = if (isPlaying) "Duraklat" else "Oynat",
                    onClick = onTogglePlay,
                    emphasized = true
                )
                if (isLive) {
                    PanelIconButton(Icons.Default.KeyboardArrowUp, "Sonraki kanal", onNextChannel)
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = JawShapes.Pill,
                color = JawColors.SurfaceElevated,
                border = BorderStroke(0.75.dp, JawColors.Border),
                modifier = Modifier
                    .height(48.dp)
                    .clip(JawShapes.Pill)
                    .clickable(onClick = onStop)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Yansıtmayı durdur",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false
) {
    val container = if (emphasized) JawColors.Accent else JawColors.SurfaceElevated
    val tint = if (emphasized) JawColors.OnAccent else JawColors.TextPrimary
    Box(
        modifier = modifier
            .size(if (emphasized) 64.dp else 48.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(if (emphasized) 34.dp else 28.dp)
        )
    }
}
