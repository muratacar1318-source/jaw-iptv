package com.tivimax.player.ui.live.modern

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.SortOption
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.components.dpadFocusable

/**
 * Canlı TV Sıralama Seçenekleri BottomSheet'i.
 * Kanal numarası (varsayılan), A-Z, Z-A ve son eklenen seçeneklerini sunar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveSortBottomSheet(
    currentSort: SortOption,
    onSortSelected: (SortOption) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = JawColors.Surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = JawColors.TextMuted) },
        shape = JawShapes.Large.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            // Başlık
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Kanalları sırala",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Kapat",
                        tint = JawColors.TextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val sortItems = listOf(
                Triple(SortOption.DEFAULT, "Kanal numarası (varsayılan)", "Küçük numaradan büyüğe"),
                Triple(SortOption.NAME_ASC, "A – Z (isme göre)", "Kanal isimlerine göre alfabetik sıra"),
                Triple(SortOption.NAME_DESC, "Z – A (isme göre)", "Z'den A'ya ters alfabetik sıra"),
                Triple(SortOption.ADDED_DESC, "Son eklenen", "Yeni eklenen kanallar üstte")
            )

            sortItems.forEach { (option, label, desc) ->
                val isSelected = currentSort == option ||
                    (option == SortOption.DEFAULT && currentSort == SortOption.RATING_DESC)

                Surface(
                    onClick = {
                        onSortSelected(option)
                        onDismiss()
                    },
                    shape = JawShapes.Medium,
                    color = if (isSelected) JawColors.Accent.copy(alpha = 0.16f) else JawColors.Card,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSelected) JawColors.Accent else JawColors.Border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .dpadFocusable(
                            focusedBorderColor = JawColors.Accent,
                            shape = JawShapes.Medium,
                            onClick = {
                                onSortSelected(option)
                                onDismiss()
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                color = if (isSelected) JawColors.Accent else JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = desc,
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Caption
                            )
                        }

                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                onSortSelected(option)
                                onDismiss()
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = JawColors.Accent)
                        )
                    }
                }
            }
        }
    }
}
