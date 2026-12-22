package com.tivimax.player.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText

@Composable
fun GlobalSearchOptionsCard(
    query: String,
    currentScope: String, // "live", "vod", "series"
    isAllCategory: Boolean,
    onSearchAllLive: () -> Unit,
    onSearchAllVod: () -> Unit,
    onSearchAllSeries: () -> Unit
) {
    Surface(
        shape = JawShapes.Medium,
        color = JawColors.Card.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, JawColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = JawColors.Accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "\"${query.take(20)}\" için diğer bölümlerde ara",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // TÜM KANALLARDA ARA
                OutlinedButton(
                    onClick = onSearchAllLive,
                    shape = JawShapes.Small,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (currentScope == "live" && isAllCategory) JawColors.Accent.copy(alpha = 0.2f) else Color.Transparent
                    ),
                    border = BorderStroke(1.dp, if (currentScope == "live" && isAllCategory) JawColors.Accent else JawColors.Border),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(JawSizes.MinTouch)
                ) {
                    Icon(Icons.Default.LiveTv, contentDescription = null, tint = JawColors.Accent, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Kanallar",
                        fontSize = JawText.Caption,
                        color = JawColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // TÜM FİLMLERDE ARA
                OutlinedButton(
                    onClick = onSearchAllVod,
                    shape = JawShapes.Small,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (currentScope == "vod" && isAllCategory) JawColors.Accent.copy(alpha = 0.2f) else Color.Transparent
                    ),
                    border = BorderStroke(1.dp, if (currentScope == "vod" && isAllCategory) JawColors.Accent else JawColors.Border),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(JawSizes.MinTouch)
                ) {
                    Icon(Icons.Default.Movie, contentDescription = null, tint = JawColors.Accent, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Filmler",
                        fontSize = JawText.Caption,
                        color = JawColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // TÜM DİZİLERDE ARA
                OutlinedButton(
                    onClick = onSearchAllSeries,
                    shape = JawShapes.Small,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (currentScope == "series" && isAllCategory) JawColors.Accent.copy(alpha = 0.2f) else Color.Transparent
                    ),
                    border = BorderStroke(1.dp, if (currentScope == "series" && isAllCategory) JawColors.Accent else JawColors.Border),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(JawSizes.MinTouch)
                ) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = JawColors.Accent, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Diziler",
                        fontSize = JawText.Caption,
                        color = JawColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
