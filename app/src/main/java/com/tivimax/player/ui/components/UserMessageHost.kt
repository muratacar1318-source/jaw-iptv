package com.tivimax.player.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.UserMessages
import kotlinx.coroutines.flow.collectLatest

/**
 * Uygulama genelindeki kısa geri bildirimleri (UserMessages) ekranın altında Snackbar olarak gösterir.
 * Telefonda alt gezinme çubuğunun üstünde durur; TV'de alt kenardan biraz yukarıda.
 * Yeni mesaj gelince eskisi kapanır.
 */
@Composable
fun UserMessageHost(modifier: Modifier = Modifier) {
    val hostState = remember { SnackbarHostState() }
    val isTv = LocalIsTvDevice.current

    LaunchedEffect(hostState) {
        UserMessages.messages.collectLatest { text ->
            hostState.showSnackbar(text)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        SnackbarHost(
            hostState = hostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = if (isTv) 32.dp else 76.dp)
                .widthIn(max = 560.dp)
        ) { data ->
            Snackbar(
                shape = JawShapes.Medium,
                containerColor = JawColors.SurfaceAccent,
                contentColor = JawColors.TextPrimary
            ) {
                Text(text = data.visuals.message, fontSize = JawText.Body)
            }
        }
    }
}
