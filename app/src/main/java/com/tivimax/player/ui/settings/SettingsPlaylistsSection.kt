package com.tivimax.player.ui.settings

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.network.UrlParts
import com.tivimax.player.data.playlist.Playlist
import com.tivimax.player.data.playlist.PlaylistAutoUpdate
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.*
import com.tivimax.player.ui.transfer.PhoneSetupDialog
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

@Composable
fun SettingsPlaylistsSection(
    viewModel: MainViewModel,
    onOpenCategoryDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playlists by viewModel.playlists.collectAsState()
    val activePlaylist by viewModel.activePlaylist.collectAsState()

    var showFormDialog by remember { mutableStateOf(false) }
    var playlistToEdit by remember { mutableStateOf<Playlist?>(null) }
    var playlistToDelete by remember { mutableStateOf<Playlist?>(null) }

    val autoUpdateHours by viewModel.playlistAutoUpdateHours.collectAsState()
    var showAutoUpdateDialog by remember { mutableStateOf(false) }

    if (showAutoUpdateDialog) {
        SettingsSelectionDialog(
            title = "Listeyi otomatik güncelle",
            subtitle = "Favorilerin ve grupların değişmez.",
            options = remember { PlaylistAutoUpdate.OPTIONS.map { (hours, label) -> SettingsChoiceItem(hours, label) } },
            selectedValue = autoUpdateHours,
            onSelect = { viewModel.setPlaylistAutoUpdateHours(it) },
            onDismiss = { showAutoUpdateDialog = false }
        )
    }

    var showPhoneSetup by remember { mutableStateOf(false) }
    if (showPhoneSetup) {
        PhoneSetupDialog(
            controller = viewModel.phoneSetup,
            onDismiss = { showPhoneSetup = false },
            onFinished = { showPhoneSetup = false }
        )
    }

    // Silme Onay Diyaloğu
    if (playlistToDelete != null) {
        val target = playlistToDelete!!
        val cancelRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (cancelRequester.requestFocusSafely()) break
            }
        }

        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            containerColor = JawColors.SurfaceElevated,
            shape = JawShapes.Large,
            title = {
                Text(
                    text = "Oynatma listesini sil",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (playlists.size == 1) {
                        "Bu listenin kanalları ve favorileri bu cihazdan silinir. Başka listen olmadığı için giriş ekranı açılır."
                    } else {
                        "Bu listenin kanalları ve favorileri bu cihazdan silinir. Diğer listelerin etkilenmez."
                    },
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    lineHeight = JawText.SectionTitle
                )
            },
            confirmButton = {
                SettingsActionButton(
                    text = "Sil",
                    variant = JawButtonVariant.DANGER,
                    onClick = {
                        val id = target.id
                        playlistToDelete = null
                        viewModel.removePlaylist(id)
                    }
                )
            },
            dismissButton = {
                SettingsActionButton(
                    text = "Vazgeç",
                    variant = JawButtonVariant.SECONDARY,
                    onClick = { playlistToDelete = null },
                    modifier = Modifier.focusRequester(cancelRequester)
                )
            }
        )
    }

    // Ekle / Düzenle Form Diyaloğu
    if (showFormDialog) {
        PlaylistFormDialog(
            playlist = playlistToEdit,
            onDismiss = {
                showFormDialog = false
                playlistToEdit = null
                viewModel.clearLoginError()
            },
            onSave = { name, serverUrl, username, password, onDone ->
                if (playlistToEdit != null) {
                    viewModel.updatePlaylist(
                        id = playlistToEdit!!.id,
                        name = name,
                        serverUrl = serverUrl,
                        username = username,
                        password = password,
                        onResult = onDone
                    )
                } else {
                    viewModel.addPlaylist(
                        name = name,
                        serverUrl = serverUrl,
                        username = username,
                        password = password,
                        onResult = onDone
                    )
                }
            },
            onSaveM3u = { name, m3uUrl, epgUrl, onDone ->
                // G-082: M3U liste ekleme/düzenleme
                if (playlistToEdit != null) {
                    viewModel.updateM3uPlaylist(
                        id = playlistToEdit!!.id,
                        name = name,
                        m3uUrl = m3uUrl,
                        epgUrl = epgUrl,
                        onResult = onDone
                    )
                } else {
                    viewModel.addM3uPlaylist(
                        name = name,
                        m3uUrl = m3uUrl,
                        epgUrl = epgUrl,
                        onResult = onDone
                    )
                }
            }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activePlaylist != null) {
            PlaylistUpdateCard(
                viewModel = viewModel,
                lastSyncAt = activePlaylist?.lastSyncAt.orEmpty(),
                autoUpdateHours = autoUpdateHours,
                onAutoUpdateClick = { showAutoUpdateDialog = true },
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }

        if (playlists.isEmpty()) {
            Surface(
                shape = JawShapes.Large,
                color = JawColors.Surface,
                border = BorderStroke(0.75.dp, JawColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Kayıtlı oynatma listesi yok",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.BodyProminent,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Yeni bir oynatma listesi ekleyerek izlemeye başla.",
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary
                    )
                }
            }
        } else {
            playlists.forEach { pl ->
                val isActive = (pl.id == activePlaylist?.id)
                PlaylistCard(
                    playlist = pl,
                    isActive = isActive,
                    onSwitch = { viewModel.switchPlaylist(pl.id) },
                    onEdit = {
                        playlistToEdit = pl
                        showFormDialog = true
                    },
                    onDelete = { playlistToDelete = pl }
                )
            }
        }

        // Yeni Liste Ekle Butonu
        SettingsActionButton(
            text = "Yeni liste ekle",
            variant = JawButtonVariant.PRIMARY,
            icon = Icons.Default.Add,
            onClick = {
                playlistToEdit = null
                showFormDialog = true
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (LocalIsTvDevice.current) {
            SettingsActionButton(
                text = "Telefondan ekle",
                variant = JawButtonVariant.SECONDARY,
                icon = Icons.Default.PhoneAndroid,
                onClick = { showPhoneSetup = true },
                modifier = Modifier.fillMaxWidth()
            )
        }

        SettingsGroupCard(title = "Kategoriler", modifier = Modifier.padding(top = 6.dp)) {
            SettingsActionRow(
                title = "Kategorileri düzenle",
                subtitle = "İstemediğini gizle, sık izlediğini en üste sabitle",
                icon = Icons.Default.Tune,
                onClick = onOpenCategoryDialog
            )
        }
    }
}

/** Aktif listenin güncellenmesiyle ilgili her şey: elle güncelleme, ilerleme, sıklık ve program rehberi. */
@Composable
private fun PlaylistUpdateCard(
    viewModel: MainViewModel,
    lastSyncAt: String,
    autoUpdateHours: Int,
    onAutoUpdateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val syncState by viewModel.playlistSyncState.collectAsState()
    val epgDownloadEnabled by viewModel.epgDownloadEnabled.collectAsState()
    val isSyncing = syncState.isSyncing
    val canResume by viewModel.canResumePlaylistUpdate.collectAsState()
    val hasProblem = !isSyncing && canResume

    SettingsGroupCard(title = "Liste güncelleme", modifier = modifier) {
        // Tek satır: düğmenin yeri ve odağı güncelleme başlayınca değişmez
        SettingsActionRow(
            title = if (isSyncing) "Güncellemeyi durdur" else "Listeyi şimdi güncelle",
            subtitle = when {
                isSyncing -> "Güncelleniyor… %${syncState.overallPercentage}"
                hasProblem -> syncState.errorMessage ?: "Yarım kaldı. Seçince kaldığı yerden sürer."
                else -> "Son güncelleme: ${AccountInfoFormatter.formatLastSync(lastSyncAt)}"
            },
            icon = if (isSyncing) Icons.Default.Close else Icons.Default.Sync,
            accentColor = if (hasProblem) JawColors.Danger else JawColors.Accent,
            onClick = {
                when {
                    isSyncing -> viewModel.stopPlaylistUpdateByUser()
                    hasProblem -> viewModel.resumePlaylistUpdate()
                    else -> viewModel.refreshPlaylistContent()
                }
            }
        )
        if (isSyncing) {
            JawProgressBar(
                progress = { syncState.overallPercentage / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .height(3.dp)
                    .clip(JawShapes.Pill),
                color = JawColors.Accent,
                trackColor = JawColors.Border
            )
        }
        SettingsGroupDivider()
        SettingsValueRow(
            title = "Kendiliğinden güncelle",
            subtitle = "Süresi geçmişse uygulamaya girince yenilenir",
            valueText = PlaylistAutoUpdate.label(autoUpdateHours),
            icon = Icons.Default.Autorenew,
            onClick = onAutoUpdateClick
        )
        SettingsGroupDivider()
        // G-060: Program rehberini toplu indir (zayıf TV kutularında kapatılabilir)
        SettingsToggleRow(
            title = "Program rehberini indir",
            subtitle = if (epgDownloadEnabled) {
                "2 günlük yayın akışı arka planda iner"
            } else {
                "Kapalı; her kanalın programı ayrı istenir"
            },
            checked = epgDownloadEnabled,
            icon = Icons.Default.DateRange,
            onCheckedChange = { viewModel.setEpgDownloadEnabled(it) }
        )
    }
}

@Composable
private fun PlaylistCard(
    playlist: Playlist,
    isActive: Boolean,
    onSwitch: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = JawShapes.Large,
        color = JawColors.Surface,
        border = BorderStroke(
            width = if (isActive) 1.dp else 0.75.dp,
            color = if (isActive) JawColors.Accent.copy(alpha = 0.55f) else JawColors.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(JawShapes.Small)
                        .background(
                            if (isActive) JawColors.Accent.copy(alpha = 0.16f) else JawColors.SurfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                        contentDescription = null,
                        tint = if (isActive) JawColors.Accent else JawColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = playlist.name,
                        color = JawColors.TextPrimary,
                        fontSize = JawText.BodyProminent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val formattedSync = AccountInfoFormatter.formatLastSync(playlist.lastSyncAt)
                    Text(
                        // G-082: M3U listede kullanıcı adı yok; adres gösterilmez
                        text = "${if (playlist.isM3u) "Liste adresi" else playlist.username} · $formattedSync",
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val (statusLabel, statusColor) = when {
                    isActive -> "Aktif" to JawColors.Accent
                    playlist.isSynced -> "Hazır" to JawColors.Success
                    else -> "İndirilmedi" to JawColors.TextMuted
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = statusLabel,
                        color = statusColor,
                        fontSize = JawText.Caption,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isActive) {
                    SettingsActionButton(
                        text = "Geç",
                        variant = JawButtonVariant.PRIMARY,
                        onClick = onSwitch,
                        modifier = Modifier.weight(1f)
                    )
                }
                SettingsActionButton(
                    text = "Düzenle",
                    variant = JawButtonVariant.SECONDARY,
                    icon = Icons.Default.Edit,
                    onClick = onEdit,
                    modifier = if (isActive) Modifier.weight(1f) else Modifier
                )
                SettingsActionButton(
                    text = "Sil",
                    variant = JawButtonVariant.DANGER_QUIET,
                    icon = Icons.Default.DeleteOutline,
                    onClick = onDelete,
                    modifier = if (isActive) Modifier.weight(1f) else Modifier
                )
            }
        }
    }
}

@Composable
fun PlaylistFormDialog(
    playlist: Playlist?,
    onDismiss: () -> Unit,
    onSave: (name: String, serverUrl: String, username: String, password: String, onDone: (Result<Playlist>) -> Unit) -> Unit,
    onSaveM3u: (name: String, m3uUrl: String, epgUrl: String, onDone: (Result<Playlist>) -> Unit) -> Unit = { _, _, _, _ -> }
) {
    var name by remember { mutableStateOf(playlist?.name ?: "") }
    var username by remember { mutableStateOf(playlist?.username ?: "") }
    var password by remember { mutableStateOf(playlist?.password ?: "") }
    var isCustomServer by remember {
        mutableStateOf(playlist != null && playlist.serverUrl.isNotBlank() && !AppConfig.isJawServer(playlist.serverUrl))
    }
    var customServerUrl by remember {
        mutableStateOf(if (playlist != null && !AppConfig.isJawServer(playlist.serverUrl)) playlist.serverUrl else "")
    }
    var isSecure by remember { mutableStateOf(UrlParts.secureChoiceIn(playlist?.serverUrl.orEmpty()) == true) }
    var passwordVisible by remember { mutableStateOf(false) }
    // G-082: Liste türü (düzenlemede değiştirilemez) ve M3U alanları
    var isM3u by remember { mutableStateOf(playlist?.isM3u == true) }
    var m3uUrl by remember { mutableStateOf(playlist?.m3uUrl ?: "") }
    var epgUrl by remember { mutableStateOf(playlist?.epgUrl ?: "") }
    var isChecking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val nameFocusRequester = remember { FocusRequester() }
    val isTv = LocalIsTvDevice.current

    val canSave = if (isM3u) {
        name.isNotBlank() && m3uUrl.isNotBlank()
    } else {
        name.isNotBlank() && username.isNotBlank() && password.isNotBlank() &&
            (!isCustomServer || customServerUrl.isNotBlank())
    }

    val selectSecurity: (Boolean) -> Unit = { secure ->
        isSecure = secure
        // Kutudaki adres seçimle çelişmesin
        if (UrlParts.secureChoiceIn(customServerUrl) != null) {
            customServerUrl = UrlParts.withSecurity(customServerUrl, secure)
        }
    }

    val submitSave: () -> Unit = {
        keyboardController?.hide()
        if (!isChecking && canSave && isM3u) {
            isChecking = true
            errorMessage = null
            onSaveM3u(name.trim(), m3uUrl.trim(), epgUrl.trim()) { result ->
                isChecking = false
                result.fold(
                    onSuccess = { onDismiss() },
                    onFailure = { err ->
                        Log.w("SettingsPlaylists", "M3U liste kaydedilemedi: ${err.javaClass.simpleName}")
                        // İleti uygulamanın kendi metnidir; ham istisna bu yoldan gelmez
                        errorMessage = err.message ?: "Liste açılamadı. Adresi kontrol et."
                    }
                )
            }
        } else if (!isChecking && canSave) {
            isChecking = true
            errorMessage = null
            val effectiveServer =
                if (isCustomServer) UrlParts.withSecurity(customServerUrl, isSecure) else AppConfig.jawServerUrl(isSecure)
            onSave(name.trim(), effectiveServer, username.trim(), password.trim()) { result ->
                isChecking = false
                result.fold(
                    onSuccess = { onDismiss() },
                    onFailure = { err ->
                        Log.w("SettingsPlaylists", "Liste kaydedilemedi: ${err.javaClass.simpleName}")
                        // İleti uygulamanın kendi metnidir; ham istisna bu yoldan gelmez
                        errorMessage = err.message ?: "Sunucuya bağlanılamadı. Bilgilerini kontrol et."
                    }
                )
            }
        } else {
            focusManager.moveFocus(FocusDirection.Down)
        }
    }

    Dialog(
        onDismissRequest = { if (!isChecking) onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (nameFocusRequester.requestFocusSafely()) break
            }
        }
        // Hata düğmeleri aşağı iter; ikisi de görünsün
        val formScroll = rememberScrollState()
        LaunchedEffect(errorMessage) {
            if (errorMessage == null) return@LaunchedEffect
            withFrameNanos { }
            formScroll.animateScrollTo(formScroll.maxValue)
        }
        Surface(
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.92f)
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(formScroll)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (playlist == null) "Yeni liste ekle" else "Listeyi düzenle",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JawColors.Accent,
                    unfocusedBorderColor = JawColors.Border,
                    focusedLabelColor = JawColors.Accent,
                    unfocusedLabelColor = JawColors.TextSecondary,
                    focusedContainerColor = JawColors.Surface,
                    unfocusedContainerColor = JawColors.Surface,
                    focusedTextColor = JawColors.TextPrimary,
                    unfocusedTextColor = JawColors.TextPrimary
                )

                OutlinedTextField(
                    keyboardOptions = tvKeyboardOptions(
                        KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next
                        )
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Liste adı") },
                    placeholder = { Text("Evdeki liste") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = JawShapes.Medium,
                    modifier = Modifier
                        .tvOpenKeyboardOnOk()
                        .focusRequester(nameFocusRequester)
                        .fillMaxWidth()
                )

                if (playlist == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Liste türü",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsChoiceChip(
                                label = "Kullanıcı adı ve şifre",
                                selected = !isM3u,
                                onClick = { isM3u = false; errorMessage = null },
                                modifier = Modifier.weight(1f)
                            )
                            SettingsChoiceChip(
                                label = "Liste adresi (M3U)",
                                selected = isM3u,
                                onClick = { isM3u = true; errorMessage = null },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (isM3u) {
                    OutlinedTextField(
                        keyboardOptions = tvKeyboardOptions(
                            KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next
                            )
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        value = m3uUrl,
                        onValueChange = { m3uUrl = it },
                        label = { Text("Liste adresi") },
                        placeholder = { Text("Sağlayıcından aldığın liste adresi") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Link, contentDescription = null, tint = JawColors.TextSecondary)
                        },
                        colors = fieldColors,
                        shape = JawShapes.Medium,
                        modifier = Modifier
                            .tvOpenKeyboardOnOk()
                            .fillMaxWidth()
                    )

                    OutlinedTextField(
                        keyboardOptions = tvKeyboardOptions(
                            KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done
                            )
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { submitSave() }
                        ),
                        value = epgUrl,
                        onValueChange = { epgUrl = it },
                        label = { Text("Program rehberi adresi (isteğe bağlı)") },
                        placeholder = { Text("Boş bırakılabilir") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = JawColors.TextSecondary)
                        },
                        colors = fieldColors,
                        shape = JawShapes.Medium,
                        modifier = Modifier
                            .tvOpenKeyboardOnOk()
                            .fillMaxWidth()
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Sunucu",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsChoiceChip(
                                label = "JAW sunucusu",
                                selected = !isCustomServer,
                                onClick = { isCustomServer = false },
                                modifier = Modifier.weight(1f)
                            )
                            SettingsChoiceChip(
                                label = "Başka sunucu",
                                selected = isCustomServer,
                                onClick = { isCustomServer = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (isCustomServer) {
                        OutlinedTextField(
                            keyboardOptions = tvKeyboardOptions(
                                KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                )
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            value = customServerUrl,
                            onValueChange = { address ->
                                customServerUrl = address
                                // Adresin başında http/https yazıyorsa seçim ona uyar
                                UrlParts.secureChoiceIn(address)?.let { isSecure = it }
                            },
                            label = { Text("Sunucu adresi") },
                            placeholder = { Text("Sağlayıcından aldığın adres") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Dns, contentDescription = null, tint = JawColors.TextSecondary)
                            },
                            colors = fieldColors,
                            shape = JawShapes.Medium,
                            modifier = Modifier
                                .tvOpenKeyboardOnOk()
                                .fillMaxWidth()
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Bağlantı",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsChoiceChip(
                                label = "Normal bağlantı",
                                selected = !isSecure,
                                onClick = { selectSecurity(false) },
                                modifier = Modifier.weight(1f)
                            )
                            SettingsChoiceChip(
                                label = "Güvenli bağlantı",
                                selected = isSecure,
                                onClick = { selectSecurity(true) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    OutlinedTextField(
                        keyboardOptions = tvKeyboardOptions(
                            KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next
                            )
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Kullanıcı adı") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null, tint = JawColors.TextSecondary)
                        },
                        colors = fieldColors,
                        shape = JawShapes.Medium,
                        modifier = Modifier
                            .tvOpenKeyboardOnOk()
                            .fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Şifre") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = JawColors.TextSecondary)
                            },
                            // Kumanda alanın içindeki düğmeye giremez; TV'de düğme alanın yanındadır
                            trailingIcon = if (isTv) null else {
                                {
                                    SettingsIconActionButton(
                                        icon = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster",
                                        onClick = { passwordVisible = !passwordVisible },
                                        tint = JawColors.TextSecondary,
                                        modifier = Modifier.padding(end = 4.dp)
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            colors = fieldColors,
                            shape = JawShapes.Medium,
                            keyboardOptions = tvKeyboardOptions(
                                KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                )
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { submitSave() }
                            ),
                            modifier = Modifier
                                .tvOpenKeyboardOnOk(exitRight = true)
                                .weight(1f)
                        )
                        if (isTv) {
                            SettingsIconActionButton(
                                icon = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster",
                                onClick = { passwordVisible = !passwordVisible },
                                tint = JawColors.TextSecondary,
                                // Alanın üstündeki etiket payı kadar aşağıda: kutuyla ortalanır
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }

                }

                Spacer(modifier = Modifier.height(2.dp))

                if (errorMessage != null) {
                    Surface(
                        color = JawColors.Danger.copy(alpha = 0.14f),
                        shape = JawShapes.Medium,
                        border = BorderStroke(0.75.dp, JawColors.Danger.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage!!,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Secondary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsActionButton(
                        text = "Vazgeç",
                        variant = JawButtonVariant.SECONDARY,
                        enabled = !isChecking,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )

                    SettingsActionButton(
                        text = if (isChecking) "Kontrol ediliyor…" else "Kaydet",
                        variant = JawButtonVariant.PRIMARY,
                        // Kontrol sürerken de etkin: kumanda odağı kaybolmaz, basış isLoading ile yok sayılır
                        enabled = isChecking || canSave,
                        isLoading = isChecking,
                        onClick = submitSave,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
