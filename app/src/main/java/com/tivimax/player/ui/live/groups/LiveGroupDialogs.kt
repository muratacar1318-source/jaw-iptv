package com.tivimax.player.ui.live.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.preferences.LiveChannelGroup
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawIconButton
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.jawPanel
import kotlinx.coroutines.delay

/** Diyalog açılınca odağı ilk öğeye verir (TV kumandası için; telefonda zararsız). */
@Composable
private fun FocusOnOpen(requester: FocusRequester) {
    LaunchedEffect(requester) {
        for (attempt in 0 until 3) {
            delay(60L)
            if (requester.requestFocusSafely()) break
        }
    }
}

@Composable
private fun GroupDialogFrame(
    title: String,
    subtitle: String?,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 300.dp, max = 460.dp)
                .jawPanel(JawShapes.Large)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            content()
        }
    }
}

/** Tek satırlık, tek odak hedefli liste öğesi (grup seçimi, "Yeni grup" vb.). */
@Composable
private fun GroupListRow(
    title: String,
    icon: ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    trailing: String? = null,
    trailingColor: androidx.compose.ui.graphics.Color = JawColors.TextMuted,
    checked: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        shape = JawShapes.Small,
        color = when {
            isFocused -> JawColors.SurfaceVariant
            checked -> JawColors.Accent.copy(alpha = 0.12f)
            else -> JawColors.SurfaceElevated
        },
        border = if (checked && !isFocused) BorderStroke(1.dp, JawColors.Accent.copy(alpha = 0.6f)) else null,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .dpadFocusable(
                shape = JawShapes.Small,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (checked) Icons.Default.CheckCircle else icon,
                contentDescription = null,
                tint = if (checked) JawColors.Accent else iconTint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.Body,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing,
                    color = trailingColor,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * "Gruba ekle": kanalın eklenebileceği gruplar + "Yeni grup". Kanal zaten bir gruptaysa o satır
 * işaretli görünür ve seçilince "Gruptan çıkar" olur.
 */
@Composable
fun AddToGroupDialog(
    channel: LiveStream,
    groups: List<LiveChannelGroup>,
    onToggleGroup: (groupId: String) -> Unit,
    onCreateGroup: (name: String) -> Unit,
    onDismiss: () -> Unit
) {
    var showNameInput by remember { mutableStateOf(false) }
    val channelKey = channel.streamId.toString()

    if (showNameInput) {
        GroupNameDialog(
            title = "Yeni grup",
            initialName = "",
            confirmLabel = "Oluştur ve ekle",
            onConfirm = { name ->
                onCreateGroup(name)
                showNameInput = false
                onDismiss()
            },
            onDismiss = { showNameInput = false }
        )
        return
    }

    val firstFocus = remember { FocusRequester() }
    GroupDialogFrame(title = "Gruba ekle", subtitle = channel.name, onDismiss = onDismiss) {
        FocusOnOpen(firstFocus)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 340.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "new_group") {
                GroupListRow(
                    title = "Yeni grup",
                    icon = Icons.Default.Add,
                    iconTint = JawColors.Accent,
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = { showNameInput = true }
                )
            }
            itemsIndexed(groups, key = { _, g -> "grp_${g.id}" }) { _, group ->
                val inGroup = group.channelIds.contains(channelKey)
                GroupListRow(
                    title = group.name,
                    icon = Icons.Default.Folder,
                    iconTint = JawColors.TextSecondary,
                    trailing = if (inGroup) "Gruptan çıkar" else "${group.channelIds.size} kanal",
                    trailingColor = if (inGroup) JawColors.Danger else JawColors.TextMuted,
                    checked = inGroup,
                    onClick = { onToggleGroup(group.id) }
                )
            }
        }
        JawButton(
            text = "Kapat",
            onClick = onDismiss,
            variant = JawButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Grup adı girme (yeni grup / yeniden adlandır). */
@Composable
fun GroupNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    placeholder: String = "Grup adı (ör. Spor)",
    maxLength: Int = LiveGroups.MAX_NAME_LENGTH,
    /** Verilirse altta bir düğme daha görünür (ör. listedeki ada dönmek için). */
    resetLabel: String? = null,
    onReset: () -> Unit = {}
) {
    var name by remember { mutableStateOf(initialName) }
    val fieldFocus = remember { FocusRequester() }
    val isValid = LiveGroups.cleanName(name).isNotEmpty()

    GroupDialogFrame(title = title, subtitle = subtitle, onDismiss = onDismiss) {
        FocusOnOpen(fieldFocus)
        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= maxLength || it.length < name.length) name = it },
            singleLine = true,
            placeholder = { Text(placeholder, color = JawColors.TextMuted) },
            shape = JawShapes.Medium,
            keyboardOptions = tvKeyboardOptions(KeyboardOptions(imeAction = ImeAction.Done)),
            keyboardActions = KeyboardActions(onDone = { if (isValid) onConfirm(name) }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = JawColors.FocusBorder,
                unfocusedBorderColor = JawColors.Border,
                focusedContainerColor = JawColors.Surface,
                unfocusedContainerColor = JawColors.Surface,
                focusedTextColor = JawColors.TextPrimary,
                unfocusedTextColor = JawColors.TextPrimary,
                cursorColor = JawColors.Accent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fieldFocus)
                .tvOpenKeyboardOnOk()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            JawButton(
                text = "Vazgeç",
                onClick = onDismiss,
                variant = JawButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
            JawButton(
                text = confirmLabel,
                onClick = { if (isValid) onConfirm(name) },
                enabled = isValid,
                modifier = Modifier.weight(1f)
            )
        }
        if (resetLabel != null) {
            JawButton(
                text = resetLabel,
                onClick = onReset,
                variant = JawButtonVariant.TEXT,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** "Gruplarım" yönetimi: yeni grup, yeniden adlandır, sil (onaylı), grup sırası. */
@Composable
fun LiveGroupManagerDialog(
    groups: List<LiveChannelGroup>,
    visibleCounts: Map<String, Int>,
    onCreate: (String) -> Unit,
    onRename: (groupId: String, name: String) -> Unit,
    onDelete: (groupId: String) -> Unit,
    onMove: (groupId: String, delta: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LiveChannelGroup?>(null) }
    var deleting by remember { mutableStateOf<LiveChannelGroup?>(null) }

    if (creating) {
        GroupNameDialog(
            title = "Yeni grup",
            initialName = "",
            confirmLabel = "Oluştur",
            onConfirm = { onCreate(it); creating = false },
            onDismiss = { creating = false }
        )
        return
    }
    renaming?.let { target ->
        GroupNameDialog(
            title = "Yeniden adlandır",
            initialName = target.name,
            confirmLabel = "Kaydet",
            onConfirm = { onRename(target.id, it); renaming = null },
            onDismiss = { renaming = null }
        )
        return
    }
    deleting?.let { target ->
        DeleteGroupConfirmDialog(
            groupName = target.name,
            onConfirm = { onDelete(target.id); deleting = null },
            onDismiss = { deleting = null }
        )
        return
    }

    val firstFocus = remember { FocusRequester() }
    GroupDialogFrame(
        title = "Gruplarım",
        subtitle = if (groups.isEmpty()) "Henüz grubun yok. Kanalları kendi gruplarında topla." else null,
        onDismiss = onDismiss
    ) {
        FocusOnOpen(firstFocus)
        JawButton(
            text = "Yeni grup",
            onClick = { creating = true },
            icon = Icons.Default.Add,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstFocus)
        )
        if (groups.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(groups, key = { _, g -> "mgr_${g.id}" }) { _, group ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .jawPanel(JawShapes.Small)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                tint = JawColors.Accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = group.name,
                                color = JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${visibleCounts[group.id] ?: 0} kanal",
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            JawIconButton(
                                icon = Icons.Default.ArrowUpward,
                                contentDescription = "Yukarı taşı",
                                onClick = { onMove(group.id, -1) }
                            )
                            JawIconButton(
                                icon = Icons.Default.ArrowDownward,
                                contentDescription = "Aşağı taşı",
                                onClick = { onMove(group.id, 1) }
                            )
                            JawButton(
                                text = "Yeniden adlandır",
                                onClick = { renaming = group },
                                variant = JawButtonVariant.TEXT,
                                icon = Icons.Default.Edit,
                                modifier = Modifier.weight(1f)
                            )
                            JawIconButton(
                                icon = Icons.Default.Delete,
                                contentDescription = "Grubu sil",
                                onClick = { deleting = group }
                            )
                        }
                    }
                }
            }
        }
        JawButton(
            text = "Kapat",
            onClick = onDismiss,
            variant = JawButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun DeleteGroupConfirmDialog(
    groupName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cancelFocus = remember { FocusRequester() }
    GroupDialogFrame(
        title = "Grubu sil",
        subtitle = "\"$groupName\" grubu silinsin mi? İçindeki kanallar silinmez.",
        onDismiss = onDismiss
    ) {
        FocusOnOpen(cancelFocus)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            JawButton(
                text = "Vazgeç",
                onClick = onDismiss,
                variant = JawButtonVariant.SECONDARY,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(cancelFocus)
            )
            JawButton(
                text = "Grubu sil",
                onClick = onConfirm,
                variant = JawButtonVariant.DANGER,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
