package com.tivimax.player.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.ui.main.HomeTab
import com.tivimax.player.ui.profile.ProfileBadge
import com.tivimax.player.util.LocalIsTvDevice

/**
 * Sade ve özgün JAW üst gezinme çubuğu (Android TV ve geniş ekranlar için).
 * Sol: JAW kelime markası | Orta: Çerçevesiz sekmeler | Sağ: Liste, yenileme ve hat bilgisi.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun JawTopNavBar(
    selectedTab: HomeTab,
    onTabSelected: (HomeTab) -> Unit,
    onSearchClick: () -> Unit,
    onPlaylistsClick: () -> Unit,
    onSyncClick: () -> Unit,
    activePlaylistName: String,
    activeCons: String?,
    maxCons: String?,
    isSyncing: Boolean = false,
    syncPercentage: Int = 0,
    selectedTabFocusRequester: FocusRequester? = null,
    onBarFocusChanged: (Boolean) -> Unit = {},
    activeProfile: Profile? = null,
    onProfileClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val navTabs = listOf(
        HomeTab.DASHBOARD,
        HomeTab.LIVE_TV,
        HomeTab.MOVIES,
        HomeTab.SERIES,
        HomeTab.FAVORITES
    )
    val tabRequesters = remember { mutableMapOf<HomeTab, FocusRequester>() }
    val attachedRequesters = remember { mutableSetOf<FocusRequester>() }
    val scrollState = rememberScrollState()
    val isTv = LocalIsTvDevice.current
    // Dar tablette bütün sekmeler sığsın diye yalnız seçili sekmenin adı yazılır
    val showAllLabels = isTv || LocalConfiguration.current.screenWidthDp >= 1000
    var playlistFocused by remember { mutableStateOf(false) }
    var syncFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { onBarFocusChanged(it.hasFocus) }
            .focusProperties {
                onEnter = {
                    val activeReq = selectedTabFocusRequester ?: tabRequesters[selectedTab]
                    if (activeReq != null && activeReq in attachedRequesters) {
                        activeReq.requestFocusSafely()
                    }
                }
            }
            .focusGroup()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // SOL: JAW kelime markası (logo gelene kadar yalnız yazı)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(JawShapes.Small)
                    .then(
                        if (!isTv) Modifier.clickable { onTabSelected(HomeTab.DASHBOARD) } else Modifier
                    )
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "JAW",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.BodyProminent,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // ORTA: Çerçevesiz yatay sekmeler + Arama + Ayarlar
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                navTabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val requester = if (isSelected && selectedTabFocusRequester != null) {
                        selectedTabFocusRequester
                    } else {
                        tabRequesters.getOrPut(tab) { FocusRequester() }
                    }
                    DisposableEffect(requester) {
                        attachedRequesters.add(requester)
                        onDispose { attachedRequesters.remove(requester) }
                    }
                    TopNavPillItem(
                        icon = tab.icon,
                        label = tab.title,
                        selected = isSelected,
                        onClick = { onTabSelected(tab) },
                        modifier = Modifier.focusRequester(requester),
                        showLabel = showAllLabels || isSelected
                    )
                }

                TopNavPillItem(
                    icon = Icons.Default.Search,
                    label = "Ara",
                    selected = false,
                    onClick = onSearchClick,
                    showLabel = showAllLabels
                )

                val isSettingsSelected = selectedTab == HomeTab.SETTINGS
                val settingsRequester = if (isSettingsSelected && selectedTabFocusRequester != null) {
                    selectedTabFocusRequester
                } else {
                    tabRequesters.getOrPut(HomeTab.SETTINGS) { FocusRequester() }
                }
                DisposableEffect(settingsRequester) {
                    attachedRequesters.add(settingsRequester)
                    onDispose { attachedRequesters.remove(settingsRequester) }
                }
                TopNavPillItem(
                    icon = HomeTab.SETTINGS.icon,
                    label = HomeTab.SETTINGS.title,
                    selected = isSettingsSelected,
                    onClick = { onTabSelected(HomeTab.SETTINGS) },
                    modifier = Modifier.focusRequester(settingsRequester),
                    showLabel = showAllLabels || isSettingsSelected
                )
            }

            // SAĞ: Liste Seçici, Yenileme ve Hat Göstergesi
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // G-076: 2+ profil varsa aktif profil rozeti (32dp görünen, 48dp dokunma alanı)
                if (activeProfile != null) {
                    ProfileTopBarBadge(profile = activeProfile, onClick = onProfileClick)
                }

                // Aktif Liste Seçici
                Surface(
                    shape = JawShapes.Pill,
                    color = if (playlistFocused) JawColors.SurfaceElevated else JawColors.Surface,
                    border = if (!playlistFocused) BorderStroke(0.75.dp, JawColors.Border) else null,
                    modifier = Modifier
                        .height(34.dp)
                        .widthIn(max = 152.dp)
                        .dpadFocusable(
                            shape = JawShapes.Pill,
                            focusedBorderColor = JawColors.FocusBorder,
                            scale = 1.035f,
                            onClick = onPlaylistsClick,
                            onFocusStateChange = { playlistFocused = it }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                            contentDescription = null,
                            tint = if (playlistFocused) JawColors.Accent else JawColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = activePlaylistName,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = if (playlistFocused) JawColors.Accent else JawColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // Yenileme / Senkronizasyon Düğmesi
                Surface(
                    shape = JawShapes.Pill,
                    color = when {
                        syncFocused -> JawColors.SurfaceElevated
                        isSyncing -> JawColors.Accent.copy(alpha = 0.14f)
                        else -> Color.Transparent
                    },
                    modifier = Modifier
                        .height(34.dp)
                        .dpadFocusable(
                            shape = JawShapes.Pill,
                            focusedBorderColor = JawColors.FocusBorder,
                            scale = 1.035f,
                            onClick = onSyncClick,
                            onFocusStateChange = { syncFocused = it }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = JawColors.Accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "%$syncPercentage",
                                color = JawColors.TextPrimary,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "İçeriği güncelle",
                                tint = if (syncFocused) JawColors.Accent else JawColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Sakin Hat Sayacı Göstergesi (hesap bilgisi yoksa uydurma sayı yerine gizlenir)
                if (activeCons != null && maxCons != null) {
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(JawShapes.Pill)
                            .background(JawColors.Surface)
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(JawColors.Success)
                        )
                        Text(
                            text = "$activeCons/$maxCons",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // İnce yatay ayırıcı çizgi
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(0.75.dp)
                .background(JawColors.Border)
        )
    }
}

/** G-076: Üst çubukta aktif profil rozeti; dokununca profil seçici açılır. */
@Composable
fun ProfileTopBarBadge(profile: Profile, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(48.dp)
            .dpadFocusable(
                shape = JawShapes.Pill,
                focusedBorderColor = JawColors.FocusBorder,
                scale = 1.06f,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        ProfileBadge(profile = profile, size = 32.dp)
    }
}

@Composable
private fun TopNavPillItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = JawShapes.Pill

    val containerColor = when {
        isFocused -> JawColors.SurfaceElevated
        selected -> JawColors.SurfaceElevated.copy(alpha = 0.65f)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(containerColor)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = shape,
                scale = 1.035f,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
            .padding(horizontal = if (showLabel) 12.dp else 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    selected || isFocused -> JawColors.Accent
                    else -> JawColors.TextMuted
                },
                modifier = Modifier.size(15.dp)
            )
            if (showLabel) {
                Text(
                    text = label,
                    color = if (selected || isFocused) JawColors.TextPrimary else JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (selected && !isFocused) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .width(18.dp)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(JawColors.Accent)
            )
        }
    }
}
