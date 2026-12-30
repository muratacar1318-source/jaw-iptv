package com.tivimax.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.util.splitMediaTitle

private val PosterShape = RoundedCornerShape(10.dp)
private val PosterBadgeShape = RoundedCornerShape(6.dp)

/**
 * Sinematik 2:3 Afiş Kartı
 * - Tam kenarlıksız 2:3 afiş, 10dp keskin köşe yuvarlaklığı
 * - Odaklanmadığında sıfır çerçeve, odaklandığında net 2dp odak çerçevesi
 * - Afişin üstüne kısa [badge] ("Yeni bölüm") dışında yazı binmez; ad altta, yıl ve puan onun altındaki tek satırda
 */
@Composable
fun MediaPosterCard(
    imageUrl: String?,
    title: String,
    subtitle: String,
    rating: String? = null,
    watchProgress: Float = 0f,
    isFavorite: Boolean = false,
    badge: String? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit
) {
    MediaPosterCardBox(
        imageUrl = imageUrl,
        title = title,
        subtitle = subtitle,
        rating = rating,
        watchProgress = watchProgress,
        isFavorite = isFavorite,
        badge = badge,
        onFocusChange = onFocusChange,
        onClick = onClick,
        modifier = Modifier
    )
}

/**
 * `FocusRequester` gibi ek modifier gereken katalog ızgaraları için dahili tek-hedef kart bileşeni.
 * DİKKAT: Tek bir odak + tıklama hedefi (`dpadFocusable(onClick = ...)`) içerir.
 */
@Composable
internal fun MediaPosterCardBox(
    imageUrl: String?,
    title: String,
    subtitle: String,
    rating: String? = null,
    watchProgress: Float = 0f,
    isFavorite: Boolean = false,
    badge: String? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanRating = remember(rating) { formatRatingBadge(rating) }
    val mediaTitle = remember(title) { splitMediaTitle(title) }
    val caption = remember(mediaTitle, subtitle) { posterCaption(mediaTitle.year, subtitle) }
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = PosterShape,
                drawFocusBorder = false,
                onClick = onClick,
                onFocusStateChange = { focused ->
                    isFocused = focused
                    onFocusChange?.invoke(focused)
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(PosterShape)
                .background(JawColors.Surface)
                .then(
                    if (isFocused) {
                        Modifier.border(3.dp, JawColors.FocusBorder, PosterShape)
                    } else {
                        Modifier
                    }
                )
        ) {
            AsyncShimmerImage(
                model = imageUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                placeholderIcon = Icons.Default.Movie,
                modifier = Modifier.fillMaxSize()
            )

            // Sol Üst: Sade favori yıldızı
            if (isFavorite) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(PosterBadgeShape)
                        .background(JawColors.OverlayPill)
                        .padding(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = JawColors.Gold,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }

            // Sol alt: üstteki yıldızla dar afişte çakışmaz
            if (badge != null) {
                Text(
                    text = badge,
                    color = JawColors.OnAccent,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(PosterBadgeShape)
                        .background(JawColors.Accent)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            // Alt Kenar: İnce izleme ilerleme çubuğu
            if (watchProgress > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(watchProgress.coerceIn(0f, 1f))
                            .background(JawColors.Accent)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = mediaTitle.name,
            color = if (isFocused) JawColors.TextPrimary else JawColors.TextPrimary.copy(alpha = 0.90f),
            fontSize = JawText.Secondary,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        // Bilgi olmasa da satır yeri korunur: raf kaydırılırken yükseklik oynamaz
        Row(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (caption.isNotEmpty() || cleanRating == null) {
                Text(
                    text = caption,
                    color = JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            if (cleanRating != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = "Puan",
                        tint = JawColors.Gold,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = cleanRating,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Caption,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

/** Yıl + alt bilgi; yıl alt bilgide zaten varsa ve "Film"/"Dizi" gibi ekrandan belli olan türler yazılmaz. */
private fun posterCaption(year: String?, subtitle: String): String {
    val parts = subtitle.split('•', '·').map { it.trim() }.filter { it.isNotEmpty() && it != "Film" && it != "Dizi" }
    return (if (year == null || year in parts) parts else listOf(year) + parts).joinToString(" · ")
}

private fun formatRatingBadge(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val num = trimmed.substringBefore("/").replace(',', '.').toFloatOrNull() ?: return null
    if (num <= 0f) return null
    return if (num == num.toInt().toFloat()) {
        "${num.toInt()}"
    } else {
        String.format(java.util.Locale.US, "%.1f", num)
    }
}
