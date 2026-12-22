package com.tivimax.player.ui.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val SEARCH_DELAY_MS = 200L

/**
 * Kanal adında arama. Süzme arka planda yapılır; binlerce kanalda yazarken ekran takılmaz.
 * İlk sonuç hazır olana kadar null döner, sonra yeni sonuç gelene dek eskisi ekranda kalır.
 */
@Composable
internal fun channelSearchResults(channels: List<LiveStream>, query: String): State<List<LiveStream>?> =
    produceState<List<LiveStream>?>(initialValue = null, channels, query) {
        if (query.isBlank()) {
            value = null
            return@produceState
        }
        delay(SEARCH_DELAY_MS)
        value = withContext(Dispatchers.Default) {
            channels.filter { TurkishStringNormalizer.matches(it.name, query) }
        }
    }
