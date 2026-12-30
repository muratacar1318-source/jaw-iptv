package com.tivimax.player.ui.transfer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import kotlinx.coroutines.delay

/**
 * Karekodla telefondan kurulum. Sunucu yalnız bu pencere ekrandayken çalışır.
 * [canExport] false ise telefonda yedek indirme görünmez (henüz listesi olmayan cihaz).
 */
@Composable
fun PhoneSetupDialog(
    controller: PhoneSetupController,
    onDismiss: () -> Unit,
    onFinished: () -> Unit,
    canExport: Boolean = true
) {
    val state by controller.state.collectAsState()
    val currentOnFinished by rememberUpdatedState(onFinished)
    val closeRequester = remember { FocusRequester() }

    LifecycleStartEffect(controller, canExport) {
        controller.start(canExport)
        onStopOrDispose { controller.stop() }
    }
    LaunchedEffect(state.status) {
        if (state.status == PhoneSetupStatus.DONE) {
            delay(1_500)
            currentOnFinished()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (closeRequester.requestFocusSafely()) break
            }
        }
        // Telefonda yazarken kumandaya dokunulmaz; ekran koruyucu sunucuyu kapatmasın
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }

        Surface(
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier
                .padding(vertical = 16.dp)
                .widthIn(max = 740.dp)
                .fillMaxWidth(0.92f)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QrArea(state)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Telefondan kurulum",
                            color = JawColors.TextPrimary,
                            fontSize = JawText.ScreenTitle,
                            fontWeight = FontWeight.Bold
                        )
                        Step(1, "Telefonunu bu cihazla aynı ağa bağla.")
                        Step(2, "Telefonunun kamerasıyla karekodu okut.")
                        Step(3, "Açılan sayfada bilgilerini yazıp gönder.")
                        StatusRow(state)
                    }
                }
                state.address?.let { address ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Karekod okunmazsa bunu telefonunun tarayıcısına yaz:",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary
                        )
                        Text(
                            text = address,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.BodyProminent,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                JawButton(
                    text = "Kapat",
                    variant = JawButtonVariant.SECONDARY,
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .focusRequester(closeRequester)
                )
            }
        }
    }
}

@Composable
private fun QrArea(state: PhoneSetupState) {
    Box(modifier = Modifier.size(228.dp), contentAlignment = Alignment.Center) {
        val url = state.url
        when {
            url != null -> QrCode(
                text = url,
                description = "Telefondan kurulum karekodu",
                modifier = Modifier
                    .size(228.dp)
                    .clip(JawShapes.Small)
            )
            state.status == PhoneSetupStatus.NO_NETWORK -> Icon(
                imageVector = Icons.Default.WifiOff,
                contentDescription = null,
                tint = JawColors.TextMuted,
                modifier = Modifier.size(64.dp)
            )
            else -> CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 3.dp)
        }
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text = "$number.", color = JawColors.Accent, fontSize = JawText.BodyProminent, fontWeight = FontWeight.Bold)
        Text(text = text, color = JawColors.TextPrimary, fontSize = JawText.BodyProminent)
    }
}

@Composable
private fun StatusRow(state: PhoneSetupState) {
    val text = when (state.status) {
        PhoneSetupStatus.PREPARING -> "Hazırlanıyor…"
        PhoneSetupStatus.NO_NETWORK -> "Ağ bağlantısı yok. Cihazını Wi-Fi'ye ya da kabloyla internete bağla."
        PhoneSetupStatus.WAITING -> "Telefon bekleniyor"
        PhoneSetupStatus.WORKING -> "Bilgiler geldi, bağlanıyor…"
        PhoneSetupStatus.FAILED -> "${state.message.orEmpty()} Telefonundan yeniden gönderebilirsin."
        PhoneSetupStatus.DONE -> state.message.orEmpty()
    }
    Row(
        modifier = Modifier
            .padding(top = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (state.status) {
            PhoneSetupStatus.PREPARING, PhoneSetupStatus.WORKING ->
                CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            PhoneSetupStatus.NO_NETWORK ->
                Icon(Icons.Default.WifiOff, contentDescription = null, tint = JawColors.Danger, modifier = Modifier.size(20.dp))
            PhoneSetupStatus.WAITING ->
                Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = JawColors.TextSecondary, modifier = Modifier.size(20.dp))
            PhoneSetupStatus.FAILED ->
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = JawColors.Danger, modifier = Modifier.size(20.dp))
            PhoneSetupStatus.DONE ->
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = JawColors.Success, modifier = Modifier.size(20.dp))
        }
        Text(
            text = text,
            color = if (state.status == PhoneSetupStatus.WAITING) JawColors.TextSecondary else JawColors.TextPrimary,
            fontSize = JawText.Body
        )
    }
}
