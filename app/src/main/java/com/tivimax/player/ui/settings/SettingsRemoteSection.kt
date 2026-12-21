package com.tivimax.player.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawText

private data class RemoteKeyHelp(val key: String, val action: String)

private val FullScreenKeys = listOf(
    RemoteKeyHelp("OK", "Yayın bilgisini, TV rehberini ve son kanalları açar"),
    RemoteKeyHelp("OK basılı tut", "Hızlı menüyü açar (Menü tuşu da açar)"),
    RemoteKeyHelp("Yukarı, aşağı", "Kanal değiştirir"),
    RemoteKeyHelp("Aşağı basılı tut", "Arama açar"),
    RemoteKeyHelp("Sol", "Kanal listesini açar, bir daha basınca grupları gösterir"),
    RemoteKeyHelp("Sağ", "Önceki kanala döner"),
    RemoteKeyHelp("Sağ basılı tut", "Programın bilgisini gösterir"),
    RemoteKeyHelp("Geri", "TV rehberine döner"),
    RemoteKeyHelp("Rakamlar", "Numarası yazılan kanala geçer")
)

private val GuideKeys = listOf(
    RemoteKeyHelp("OK", "Kanalı tam ekran açar"),
    RemoteKeyHelp("OK basılı tut", "Kanal ve grup seçeneklerini açar (Menü tuşu da açar)"),
    RemoteKeyHelp("Sol, sağ", "Programlar arasında gezer; en solda grupları açar"),
    RemoteKeyHelp("Kanal +, kanal -", "Listeyi bir sayfa kaydırır (sarma tuşları da kaydırır)"),
    RemoteKeyHelp("Geri", "Grupları, bir daha basınca ana menüyü açar")
)

/** TV: kumanda tuşlarının ne yaptığını gösteren sayfa. Satırlar yalnız sayfa kaydırılabilsin diye odak alır. */
@Composable
internal fun SettingsRemoteSection() {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsGroupCard(title = "Tam ekran yayın") { RemoteKeyRows(FullScreenKeys) }
        SettingsGroupCard(title = "TV rehberi") { RemoteKeyRows(GuideKeys) }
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
