package com.tivimax.player.ui.components

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.reminder.ProgramReminder
import com.tivimax.player.data.reminder.ReminderScheduler
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.jawPanel
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

/** Uygulama içi bildirim kartı bu kadar süre sonra kendiliğinden kapanır. */
private const val REMINDER_BANNER_MS = 10_000L

/**
 * G-064: Zamanı gelen program hatırlatıcısı için ekranın üstünde uygulama içi bildirim kartı
 * ("Maç başlıyor · Kanal adı", İzle / Kapat). 10 sn sonra kendiliğinden kapanır.
 * TV'de İzle odaklı gelir; kartın açılması oynatmayı kesmez.
 */
@Composable
fun ProgramReminderHost(viewModel: MainViewModel) {
    val reminder by viewModel.inAppReminder.collectAsState()
    val current = reminder ?: return
    ProgramReminderBanner(
        reminder = current,
        onWatch = { viewModel.watchReminder(current) },
        onDismiss = { viewModel.dismissInAppReminder() }
    )
}

@Composable
private fun ProgramReminderBanner(
    reminder: ProgramReminder,
    onWatch: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTv = LocalIsTvDevice.current
    val watchFocus = remember(reminder.key) { FocusRequester() }

    LaunchedEffect(reminder.key) {
        if (isTv) {
            // Açık bir kart odağı bırakana dek ilk istek geri çevrilebilir
            for (attempt in 0 until 6) {
                delay(60L)
                if (watchFocus.requestFocusSafely()) break
            }
        }
        delay(REMINDER_BANNER_MS)
        onDismiss()
    }

    // Kart odaktayken Geri yalnız kartı kapatır, arkadaki ekrana geçmez
    BackHandler(enabled = isTv, onBack = onDismiss)

    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                // Eski Android TV'lerde sistem ilk Geri'yi odağı almak için harcar; tuş burada karşılanır
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent
                    if (!isTv || key.keyCode != KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent false
                    if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) onDismiss()
                    true
                }
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = if (isTv) 24.dp else 12.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .jawPanel(JawShapes.Large)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = JawColors.Accent,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ReminderScheduler.startingText(reminder),
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = reminder.channelName,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            JawButton(
                text = "İzle",
                icon = Icons.Default.PlayArrow,
                onClick = onWatch,
                modifier = Modifier.focusRequester(watchFocus)
            )
            JawButton(
                text = "Kapat",
                icon = Icons.Default.Close,
                variant = JawButtonVariant.SECONDARY,
                onClick = onDismiss
            )
        }
    }
}
