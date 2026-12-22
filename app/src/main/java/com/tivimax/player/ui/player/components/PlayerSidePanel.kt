package com.tivimax.player.ui.player.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import kotlinx.coroutines.delay

/**
 * Oynatıcı içi ortak yan çekmece / dikey alt panel kabı.
 *
 * - Yatayda / TV'de: Sağ kenara tam yaslı (`RectangleShape`, `fillMaxHeight()`),
 * sol kenarında 0.5dp ince çizgi bulunan koyu yarı saydam çekmecesi.
 * - Dikeyde: Üst köşeleri yuvarlatılmış, maksimum %58 yüksekliğinde alt sayfa.
 * - Karartma (scrim): Dokunulduğunda paneli kapatır; `.pointerInput` ile D-pad odak tuzağı oluşturmaz.
 * - BackHandler ile geri tuşu paneli kapatır.
 */
@Composable
fun PlayerSidePanel(
    visible: Boolean,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isPortrait: Boolean,
    firstFocusRequester: FocusRequester? = null,
    headerTrailingContent: (@Composable () -> Unit)? = null,
    headerIcon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (!visible) return

    BackHandler(enabled = visible) {
        onClose()
    }

    val defaultFocus = remember { FocusRequester() }
    val focusToUse = firstFocusRequester ?: defaultFocus

    LaunchedEffect(visible) {
        if (visible) {
            repeat(4) {
                delay(60)
                val ok = focusToUse.requestFocusSafely()
                if (ok) return@LaunchedEffect
            }
        }
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp

    Box(modifier = modifier.fillMaxSize()) {
        // Karartma / Scrim (Dokunmada kapatır; .clickable yerine pointerInput ile D-pad odak tuzağı önlenir)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(JawColors.Scrim)
                .pointerInput(onClose) {
                    detectTapGestures { onClose() }
                }
        )

        // Çekmece / Alt Sayfa Gövdesi
        AnimatedVisibility(
            visible = visible,
            enter = if (isPortrait) {
                slideInVertically(initialOffsetY = { it }) + fadeIn()
            } else {
                slideInHorizontally(initialOffsetX = { it }) + fadeIn()
            },
            exit = if (isPortrait) {
                slideOutVertically(targetOffsetY = { it }) + fadeOut()
            } else {
                slideOutHorizontally(targetOffsetX = { it }) + fadeOut()
            },
            modifier = Modifier.align(if (isPortrait) Alignment.BottomCenter else Alignment.CenterEnd)
        ) {
            Surface(
                modifier = (if (isPortrait) {
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = screenHeightDp * 0.58f)
                } else {
                    Modifier
                        .width(344.dp)
                        .fillMaxHeight()
                })
                    .pointerInput(Unit) {
                        detectTapGestures { /* Dokunmayı panel içinde yut, D-pad odak hedefi oluşturma */ }
                    },
                shape = if (isPortrait) {
                    RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                } else {
                    RectangleShape
                },
                color = JawColors.OverlayPanel
            ) {
                if (isPortrait) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 10.dp)
                                .width(36.dp)
                                .height(3.dp)
                                .clip(JawShapes.Pill)
                                .background(Color.White.copy(alpha = 0.22f))
                        )

                        PanelHeaderBar(
                            title = title,
                            headerIcon = headerIcon,
                            headerTrailingContent = headerTrailingContent,
                            firstFocusRequester = firstFocusRequester,
                            focusToUse = focusToUse,
                            onClose = onClose
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = JawColors.Border.copy(alpha = 0.45f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        content()
                    }
                } else {
                    // Yatay / TV: Sağ kenara sıfır yaslı, sol kenarda 0.5dp ince çizgi
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(JawColors.Border.copy(alpha = 0.50f))
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .displayCutoutPadding()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            PanelHeaderBar(
                                title = title,
                                headerIcon = headerIcon,
                                headerTrailingContent = headerTrailingContent,
                                firstFocusRequester = firstFocusRequester,
                                focusToUse = focusToUse,
                                onClose = onClose
                            )

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = JawColors.Border.copy(alpha = 0.45f)
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            content()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelHeaderBar(
    title: String,
    headerIcon: ImageVector?,
    headerTrailingContent: (@Composable () -> Unit)?,
    firstFocusRequester: FocusRequester?,
    focusToUse: FocusRequester,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (headerIcon != null) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = JawColors.Accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Text(
                text = title,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.SemiBold,
                color = JawColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (headerTrailingContent != null) {
                headerTrailingContent()
            }

            var isCloseFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(JawShapes.Pill)
                    .background(
                        if (isCloseFocused) JawColors.Accent else Color.White.copy(alpha = 0.08f)
                    )
                    .then(
                        if (firstFocusRequester == null) {
                            Modifier.focusRequester(focusToUse)
                        } else Modifier
                    )
                    .dpadFocusable(
                        shape = JawShapes.Pill,
                        drawFocusBorder = false,
                        scale = 1.0f,
                        onClick = onClose,
                        onFocusStateChange = { isCloseFocused = it }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Kapat",
                    tint = if (isCloseFocused) JawColors.OnAccent else JawColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
