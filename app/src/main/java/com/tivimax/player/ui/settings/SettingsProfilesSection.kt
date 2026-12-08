package com.tivimax.player.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.profile.MAIN_PROFILE_ID
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.data.profile.ProfileRepository
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.*
import com.tivimax.player.ui.profile.ProfileBadge
import com.tivimax.player.ui.profile.ProfileFormDialog
import kotlinx.coroutines.delay

/** G-076: Ayarlar → Profiller. Liste, ekle, düzenle, sil ve "Açılışta profil sor" anahtarı. */
@Composable
fun SettingsProfilesSection(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val profiles by viewModel.profiles.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val askOnStart by viewModel.askProfileOnStart.collectAsState()

    var showForm by remember { mutableStateOf(false) }
    var profileToEdit by remember { mutableStateOf<Profile?>(null) }
    var profileToDelete by remember { mutableStateOf<Profile?>(null) }

    if (profileToDelete != null) {
        val target = profileToDelete!!
        val cancelRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (cancelRequester.requestFocusSafely()) break
            }
        }
        AlertDialog(
            onDismissRequest = { profileToDelete = null },
            containerColor = JawColors.SurfaceElevated,
            shape = JawShapes.Large,
            title = {
                Text(
                    text = "Profili sil",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "${target.name} profili ve favorileri, izleme geçmişi silinsin mi?",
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
                        profileToDelete = null
                        viewModel.removeProfile(id)
                    }
                )
            },
            dismissButton = {
                SettingsActionButton(
                    text = "Vazgeç",
                    variant = JawButtonVariant.SECONDARY,
                    onClick = { profileToDelete = null },
                    modifier = Modifier.focusRequester(cancelRequester)
                )
            }
        )
    }

    if (showForm) {
        ProfileFormDialog(
            profile = profileToEdit,
            onDismiss = {
                showForm = false
                profileToEdit = null
            },
            onSave = { name, colorIndex, isKids ->
                val editing = profileToEdit
                if (editing != null) {
                    viewModel.updateProfile(
                        editing.copy(name = name, colorIndex = colorIndex, isKids = if (editing.id == MAIN_PROFILE_ID) false else isKids)
                    )
                } else {
                    viewModel.addProfile(name, colorIndex, isKids)
                }
            }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        profiles.forEach { profile ->
            ProfileCard(
                profile = profile,
                isActive = profile.id == activeProfile.id,
                onSwitch = { viewModel.selectProfile(profile.id) },
                onEdit = {
                    profileToEdit = profile
                    showForm = true
                },
                onDelete = if (ProfileRepository.canRemove(profile.id)) ({ profileToDelete = profile }) else null
            )
        }

        if (ProfileRepository.canAdd(profiles)) {
            SettingsActionButton(
                text = "Profil ekle",
                variant = JawButtonVariant.PRIMARY,
                icon = Icons.Default.Add,
                onClick = {
                    profileToEdit = null
                    showForm = true
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        SettingsGroupCard(title = "Açılış") {
            SettingsToggleRow(
                title = "Açılışta profil sor",
                subtitle = "Birden çok profil varsa uygulama açılırken \"Kim izliyor?\" sorulur",
                checked = askOnStart,
                onCheckedChange = { viewModel.setAskProfileOnStart(it) }
            )
        }
    }
}

@Composable
private fun ProfileCard(
    profile: Profile,
    isActive: Boolean,
    onSwitch: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Surface(
        shape = JawShapes.Large,
        color = JawColors.Surface,
        border = BorderStroke(
            width = if (isActive) 1.dp else 0.75.dp,
            color = if (isActive) JawColors.Accent.copy(alpha = 0.55f) else JawColors.Border.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sol: rozet + ad; dokununca bu profile geçilir
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = JawSizes.MinTouch)
                    .dpadFocusable(
                        shape = JawShapes.Medium,
                        focusedBorderColor = JawColors.FocusBorder,
                        scale = 1.01f,
                        onClick = onSwitch
                    )
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProfileBadge(profile = profile, size = 40.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name,
                        color = JawColors.TextPrimary,
                        fontSize = JawText.BodyProminent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val detail = when {
                        isActive && profile.isKids -> "Aktif · Çocuk profili"
                        isActive -> "Aktif"
                        profile.isKids -> "Çocuk profili"
                        else -> "Bu profile geç"
                    }
                    Text(
                        text = detail,
                        color = if (isActive) JawColors.Success else JawColors.TextSecondary,
                        fontSize = JawText.Caption
                    )
                }
            }
            SettingsIconActionButton(
                icon = Icons.Default.Edit,
                contentDescription = "Profili düzenle",
                onClick = onEdit
            )
            if (onDelete != null) {
                SettingsIconActionButton(
                    icon = Icons.Default.Delete,
                    contentDescription = "Profili sil",
                    tint = JawColors.Danger,
                    onClick = onDelete
                )
            }
        }
    }
}
