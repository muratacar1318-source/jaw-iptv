package com.tivimax.player.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.data.profile.ProfileRepository
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.*
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

/**
 * G-076: "Kim izliyor?" ekranı. Açılışta 2+ profil varsa ve "Açılışta profil sor" açıksa ana ekrandan önce,
 * ayrıca üst çubuktaki profil rozetine dokununca açılır. TV'de ilk odak aktif (son kullanılan) profildedir.
 */
@Composable
fun ProfileSelectScreen(viewModel: MainViewModel) {
    val profiles by viewModel.profiles.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val isTv = LocalIsTvDevice.current
    val badgeSize = if (isTv) 96.dp else 72.dp
    var showAddDialog by remember { mutableStateOf(false) }
    val activeRequester = remember { FocusRequester() }

    // Geri: profil değiştirmeden ana ekrana dön
    BackHandler { viewModel.closeProfileSelect() }

    LaunchedEffect(Unit) {
        if (isTv) {
            for (attempt in 0 until 3) {
                withFrameNanos { }
                delay(70)
                if (activeRequester.requestFocusSafely()) break
            }
        }
    }

    if (showAddDialog) {
        ProfileFormDialog(
            profile = null,
            onDismiss = { showAddDialog = false },
            onSave = { name, colorIndex, isKids -> viewModel.addProfile(name, colorIndex, isKids) }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .jawBackdrop()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isTv) 40.dp else 28.dp)
        ) {
            Text(
                text = "Kim izliyor?",
                color = JawColors.TextPrimary,
                fontSize = JawText.ScreenTitle,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 32.dp else 20.dp),
                verticalAlignment = Alignment.Top
            ) {
                profiles.forEach { profile ->
                    ProfileSelectItem(
                        profile = profile,
                        badgeSize = badgeSize,
                        isActive = profile.id == activeProfile.id,
                        onClick = { viewModel.selectProfile(profile.id) },
                        modifier = if (profile.id == activeProfile.id) Modifier.focusRequester(activeRequester) else Modifier
                    )
                }
                if (ProfileRepository.canAdd(profiles)) {
                    ProfileAddItem(badgeSize = badgeSize, onClick = { showAddDialog = true })
                }
            }
        }
    }
}

@Composable
private fun ProfileSelectItem(
    profile: Profile,
    badgeSize: androidx.compose.ui.unit.Dp,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .widthIn(min = JawSizes.MinTouch, max = badgeSize + 32.dp)
            .dpadFocusable(
                shape = JawShapes.Large,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick,
                onFocusStateChange = { focused = it }
            )
            .padding(8.dp)
    ) {
        ProfileBadge(profile = profile, size = badgeSize)
        Text(
            text = profile.name,
            color = if (focused || isActive) JawColors.TextPrimary else JawColors.TextSecondary,
            fontSize = JawText.Body,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (profile.isKids) {
            Text(
                text = "Çocuk",
                color = JawColors.TextMuted,
                fontSize = JawText.Caption
            )
        }
    }
}

@Composable
private fun ProfileAddItem(badgeSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .widthIn(min = JawSizes.MinTouch, max = badgeSize + 32.dp)
            .dpadFocusable(
                shape = JawShapes.Large,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick,
                onFocusStateChange = { focused = it }
            )
            .padding(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = JawColors.Surface,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier.size(badgeSize)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = if (focused) JawColors.TextPrimary else JawColors.TextSecondary,
                    modifier = Modifier.size(badgeSize / 2)
                )
            }
        }
        Text(
            text = "Profil ekle",
            color = JawColors.TextSecondary,
            fontSize = JawText.Body,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}
