package com.tivimax.player.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.preferences.KeySoundMode
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.tv.guide.TvRemoteAction
import com.tivimax.player.ui.tv.guide.TvRemoteMap
import com.tivimax.player.ui.tv.guide.TvRemoteSlot
import com.tivimax.player.util.UserMessages

private data class RemoteKeyHelp(val key: String, val action: String)

private val FixedKeys = listOf(
    RemoteKeyHelp("OK", "Yayın bilgisini, TV rehberini ve son kanalları açar"),
    RemoteKeyHelp("Menü", "Hızlı menüyü açar"),
    RemoteKeyHelp("Geri", "TV rehberine döner"),
    RemoteKeyHelp("Kanal +, kanal -", "Kanal değiştirir"),
    RemoteKeyHelp("Rakamlar", "Numarası yazılan kanala geçer")
)

private val GuideKeys = listOf(
    RemoteKeyHelp("OK", "Kanalı tam ekran açar"),
    RemoteKeyHelp("OK basılı tut", "Kanal ve grup seçeneklerini açar (Menü tuşu da açar)"),
    RemoteKeyHelp("Sol, sağ", "Programlar arasında gezer; en solda grupları açar"),
    RemoteKeyHelp("Kanal +, kanal -", "Listeyi bir sayfa kaydırır (sarma tuşları da kaydırır)"),
    RemoteKeyHelp("Geri", "Grupları, bir daha basınca ana menüyü açar")
)

/**
 * TV: tam ekran yayında tuşların yaptığı işi seçtirir; altta işi değişmeyen tuşlar ve rehber tuşları yazar.
 * Açıklama satırları yalnız sayfa kaydırılabilsin diye odak alır.
 */
@Composable
internal fun SettingsRemoteSection(
    remoteMap: TvRemoteMap,
    onChange: (TvRemoteMap) -> Unit,
    keySound: KeySoundMode,
    onKeySoundChange: (KeySoundMode) -> Unit
) {
    var showSoundDialog by remember { mutableStateOf(false) }
    if (showSoundDialog) {
        SettingsSelectionDialog(
            title = "Tuş sesi",
            options = remember { KeySoundMode.entries.map { SettingsChoiceItem(it, it.label, it.description) } },
            selectedValue = keySound,
            onSelect = onKeySoundChange,
            onDismiss = { showSoundDialog = false }
        )
    }
    var editedSlot by remember { mutableStateOf<TvRemoteSlot?>(null) }
    val options = remember { TvRemoteAction.entries.map { SettingsChoiceItem(it, it.label, it.description) } }

    editedSlot?.let { slot ->
        SettingsSelectionDialog(
            title = slot.fullLabel,
            subtitle = "Yayın tam ekranken bu tuş ne yapsın?",
            options = options,
            selectedValue = remoteMap.action(slot),
            onSelect = { onChange(remoteMap.with(slot, it)) },
            onDismiss = { editedSlot = null }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsGroupCard(title = "Ses") {
            SettingsValueRow(
                title = "Tuş sesi",
                subtitle = "Kumandayla gezerken ve seçerken çıkan ses",
                valueText = keySound.label,
                icon = Icons.Default.VolumeUp,
                onClick = { showSoundDialog = true }
            )
        }
        SettingsGroupCard(title = "Tam ekran yayında yön tuşları") {
            RemoteSlotRows(TvRemoteSlot.entries.filter { !it.isLong && !it.isColor }, remoteMap) { editedSlot = it }
        }
        SettingsGroupCard(title = "Basılı tutunca") {
            RemoteSlotRows(TvRemoteSlot.entries.filter { it.isLong }, remoteMap) { editedSlot = it }
        }
        SettingsGroupCard(title = "Renkli tuşlar") {
            RemoteSlotRows(TvRemoteSlot.entries.filter { it.isColor }, remoteMap) { editedSlot = it }
        }
        SettingsGroupCard(title = "Tuş düzeni") {
            SettingsActionRow(
                title = "İlk tuş düzenine dön",
                subtitle = if (remoteMap.isDefault) "Şu an ilk düzen kullanılıyor" else "Değiştirdiğin bütün tuşlar eski işine döner",
                icon = Icons.Default.Restore,
                onClick = {
                    onChange(TvRemoteMap())
                    UserMessages.show("Tuşlar ilk düzenine döndü")
                }
            )
        }
        SettingsGroupCard(title = "Tam ekran yayında değişmeyen tuşlar") { RemoteKeyRows(FixedKeys) }
        SettingsGroupCard(title = "TV rehberi") { RemoteKeyRows(GuideKeys) }
    }
}

@Composable
private fun RemoteSlotRows(slots: List<TvRemoteSlot>, remoteMap: TvRemoteMap, onEdit: (TvRemoteSlot) -> Unit) {
    slots.forEachIndexed { index, slot ->
        if (index > 0) SettingsGroupDivider()
        SettingsValueRow(
            title = slot.label,
            subtitle = "",
            valueText = remoteMap.action(slot).label,
            onClick = { onEdit(slot) }
        )
    }
}

@Composable
private fun RemoteKeyRows(keys: List<RemoteKeyHelp>) {
    keys.forEachIndexed { index, help ->
        if (index > 0) SettingsGroupDivider()
        SettingsSingleFocusSurface(onClick = {}, modifier = Modifier.fillMaxWidth()) { _ ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = help.key,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(150.dp)
                )
                Text(
                    text = help.action,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Body,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
