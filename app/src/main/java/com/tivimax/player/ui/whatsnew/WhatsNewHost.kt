package com.tivimax.player.ui.whatsnew

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

/** Pencere açılırken basılan OK arkadaki ekrana aittir; pencereyi okunmadan kapatmasın. */
private const val STRAY_OK_MS = 600L

private data class Novelty(val icon: ImageVector, val title: String, val text: String)

private val SETUP = Novelty(Icons.Default.PhoneAndroid, "Telefonla kurulum", "Televizyondaki karekodu okut, liste bilgilerini telefonunda yaz.")
private val ON_NOW = Novelty(Icons.Default.LiveTv, "Şimdi yayında", "Kanallarında o an ne olduğunu ana sayfada gör. Aramada programları da bul.")
private val FOR_YOU = Novelty(Icons.Default.AutoAwesome, "Sana özel", "İzlediklerine benzeyen film ve diziler ana sayfanda.")
private val EPISODES = Novelty(Icons.Default.FiberNew, "Yeni bölümler", "İzlediğin diziye bölüm eklenince ana sayfada görünür.")
private val FILTER = Novelty(Icons.Default.Tune, "Süzgeç", "Filmleri ve dizileri yıla, puana ve türe göre daralt.")
private val BACKUP = Novelty(Icons.Default.SaveAlt, "Yedekleme", "Listelerini, favorilerini ve ayarlarını yedekle, başka cihaza taşı.")

@Composable
fun WhatsNewHost(viewModel: MainViewModel) {
    val isPending by viewModel.whatsNew.isPending.collectAsState()
    if (!isPending) return
    val screen by viewModel.currentScreen.collectAsState()
    val isFullscreen by viewModel.isVideoFullscreen.collectAsState()
    val isChoosingProfile by viewModel.showProfileSelect.collectAsState()
    val update by viewModel.autoUpdateManager.updateInfo.collectAsState()
    // Hatırlatma kartı pencerenin altında kalırdı; kart kapanınca pencere kendiliğinden gelir
    val reminder by viewModel.inAppReminder.collectAsState()
    val isSwitching by viewModel.isSwitchingPlaylist.collectAsState()
    if (screen !is Screen.Home || isFullscreen || isChoosingProfile || update != null || reminder != null || isSwitching) return
    WhatsNewDialog(onDismiss = viewModel.whatsNew::dismiss)
}

@Composable
private fun WhatsNewDialog(onDismiss: () -> Unit) {
    val isTv = LocalIsTvDevice.current
    val items = if (isTv) listOf(SETUP, ON_NOW, FOR_YOU, EPISODES, FILTER, BACKUP) else listOf(ON_NOW, FOR_YOU, EPISODES, FILTER, SETUP, BACKUP)
    val buttonFocus = remember { FocusRequester() }
    val openedAtMs = remember { SystemClock.elapsedRealtime() }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.9f).dp

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        LaunchedEffect(Unit) {
            for (attempt in 0 until 5) {
                withFrameNanos { }
                if (buttonFocus.requestFocusSafely()) break
                delay(60)
            }
        }
        Surface(
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = if (isTv) 760.dp else 480.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(text = "JAW IPTV 3.0", color = JawColors.TextPrimary, fontSize = JawText.ScreenTitle, fontWeight = FontWeight.Bold)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Televizyonda düğme odaktayken kaydırılamaz; hepsi bir bakışta sığsın diye iki sütun
                    if (isTv) items.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            pair.forEach { NoveltyRow(it, Modifier.weight(1f)) }
                        }
                    } else items.forEach { NoveltyRow(it, Modifier.fillMaxWidth()) }
                }
                JawButton(
                    text = "Tamam",
                    onClick = { if (SystemClock.elapsedRealtime() - openedAtMs >= STRAY_OK_MS) onDismiss() },
                    modifier = Modifier.fillMaxWidth().focusRequester(buttonFocus)
                )
            }
        }
    }
}

@Composable
private fun NoveltyRow(item: Novelty, modifier: Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier.size(40.dp).clip(JawShapes.Medium).background(JawColors.Accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = item.icon, contentDescription = null, tint = JawColors.Accent, modifier = Modifier.size(22.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = item.title, color = JawColors.TextPrimary, fontSize = JawText.BodyProminent, fontWeight = FontWeight.SemiBold)
            Text(text = item.text, color = JawColors.TextSecondary, fontSize = JawText.Secondary)
        }
    }
}
