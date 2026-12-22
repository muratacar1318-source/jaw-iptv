package com.tivimax.player.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.theme.AppThemes
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/** Oynatıcı bölümündeki altyazı boyutu ve rengi; üstte örnek metin. */
@Composable
internal fun SettingsSubtitleCard(
    subtitleSize: String,
    subtitleColor: String,
    onSizeChange: (String) -> Unit,
    onColorChange: (String) -> Unit
) {
    SettingsGroupCard(title = "Altyazı görünümü") {
        val currentNorm = when (subtitleSize) {
            "KUCUK" -> "14"
            "ORTA" -> "18"
            "BUYUK" -> "22"
            "COK_BUYUK" -> "26"
            else -> subtitleSize
        }
        val previewSp = currentNorm.toFloatOrNull() ?: 18f
        val previewColor = when (subtitleColor) {
            "SARI" -> JawColors.Gold
            "YESIL" -> JawColors.Success
            "MAVI" -> AppThemes.ClassicBlue.brand
            else -> Color.White
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = JawShapes.Medium,
                color = JawColors.Background,
                border = BorderStroke(0.75.dp, JawColors.Border.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Örnek altyazı metni",
                        color = previewColor,
                        fontSize = (previewSp * 0.85f).sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Boyut",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.Medium
                )
                val sizeOptions = listOf(
                    "14" to "Küçük",
                    "18" to "Orta",
                    "22" to "Büyük",
                    "26" to "Çok büyük"
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    sizeOptions.forEach { (sizeVal, label) ->
                        SettingsChoiceChip(
                            label = label,
                            selected = currentNorm == sizeVal,
                            onClick = {
                                onSizeChange(sizeVal)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Renk",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.Medium
                )
                val colorOptions = listOf(
                    Triple("BEYAZ", "Beyaz", Color.White),
                    Triple("SARI", "Sarı", JawColors.Gold),
                    Triple("YESIL", "Yeşil", JawColors.Success),
                    Triple("MAVI", "Mavi", AppThemes.ClassicBlue.brand)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    colorOptions.forEach { (key, label, swatch) ->
                        SettingsChoiceChip(
                            label = label,
                            selected = subtitleColor == key,
                            swatchColor = swatch,
                            onClick = {
                                onColorChange(key)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
