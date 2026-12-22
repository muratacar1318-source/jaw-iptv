package com.tivimax.player.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tivimax.player.player.TiviPlayerManager
import kotlinx.coroutines.delay

/** Kanal ya da bölüm değişirken oynatma kısa süre durur; ekran bu süre dolmadan bırakılmaz. */
private const val RELEASE_DELAY_MS = 15_000L
private const val RECHECK_MS = 5_000L

/**
 * Ekran açık tutulsun mu? Oynatırken, yüklenirken ve yeniden bağlanırken evet; duraklatılınca
 * (uyku zamanlayıcısı dahil), yayın bitince ya da hata kalıcı olunca kısa süre sonra hayır.
 */
@Composable
internal fun rememberKeepScreenOn(playerManager: TiviPlayerManager): Boolean {
    val isPlaying by playerManager.isPlaying.collectAsState()
    val isBuffering by playerManager.isBuffering.collectAsState()
    val isSecondBuffering by playerManager.secondaryIsBuffering.collectAsState()
    val reconnectStatus by playerManager.reconnectStatus.collectAsState()
    val isActive = isPlaying || isBuffering || isSecondBuffering || reconnectStatus != null
    var isHeld by remember(playerManager) { mutableStateOf(true) }

    LaunchedEffect(playerManager, isActive) {
        isHeld = true
        if (isActive) return@LaunchedEffect
        delay(RELEASE_DELAY_MS)
        // İkinci ekranın çalması ve sessizce yapılan yeniden denemeler akışlardan görünmez
        while (playerManager.secondaryExoPlayer?.isPlaying == true ||
            (playerManager.isPlaybackRequested && playerManager.errorMessage.value == null)
        ) {
            delay(RECHECK_MS)
        }
        isHeld = false
    }
    return isActive || isHeld
}
