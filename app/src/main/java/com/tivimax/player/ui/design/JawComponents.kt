package com.tivimax.player.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.util.LocalIsTvDevice

/**
 * Buton Görsel Çeşitleri
 */
enum class JawButtonVariant {
    PRIMARY,
    SECONDARY,
    DANGER,
    // Liste içindeki silme: yazısı kırmızı, zemini sakin. Dolu kırmızı yalnız onay penceresinde.
    DANGER_QUIET,
    TEXT
}

/**
 * JAW Standart Buton Bileşeni
 * TV kumandası uyumlu, tek odak hedefi (çift tıklama yok), en az 44dp dokunma alanı ve Medium (12dp) köşe yuvarlaklığı.
 */
@Composable
fun JawButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: JawButtonVariant = JawButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val isTv = LocalIsTvDevice.current
    val minHeight = if (isTv) JawSizes.ButtonHeightTv else JawSizes.ButtonHeight
    var isFocused by remember { mutableStateOf(false) }

    val baseContainerColor = when (variant) {
        JawButtonVariant.PRIMARY -> JawColors.Accent
        JawButtonVariant.SECONDARY -> if (isFocused) JawColors.SurfaceElevated else JawColors.Surface
        JawButtonVariant.DANGER -> JawColors.Danger
        JawButtonVariant.DANGER_QUIET -> if (isFocused) JawColors.SurfaceElevated else JawColors.Surface
        JawButtonVariant.TEXT -> if (isFocused) JawColors.SurfaceElevated else Color.Transparent
    }

    val contentColor = when (variant) {
        JawButtonVariant.PRIMARY -> JawColors.OnAccent
        JawButtonVariant.SECONDARY -> JawColors.TextPrimary
        JawButtonVariant.DANGER -> Color.White
        JawButtonVariant.DANGER_QUIET -> JawColors.Danger
        JawButtonVariant.TEXT -> JawColors.Accent
    }

    val border = when (variant) {
        JawButtonVariant.SECONDARY, JawButtonVariant.DANGER_QUIET -> if (!isFocused) BorderStroke(0.75.dp, JawColors.Border) else null
        else -> null
    }

    val focusedBorder = when (variant) {
        JawButtonVariant.DANGER -> Color.White
        else -> JawColors.FocusBorder
    }

    Surface(
        shape = JawShapes.Medium,
        color = if (enabled) baseContainerColor else baseContainerColor.copy(alpha = 0.38f),
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.38f),
        border = border,
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .then(
                if (enabled) {
                    Modifier.dpadFocusable(
                        shape = JawShapes.Medium,
                        focusedBorderColor = focusedBorder,
                        isAccentFilled = variant == JawButtonVariant.PRIMARY,
                        onClick = onClick,
                        onFocusStateChange = { isFocused = it }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) contentColor else contentColor.copy(alpha = 0.38f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                fontSize = JawText.Body,
                fontWeight = if (variant == JawButtonVariant.PRIMARY || variant == JawButtonVariant.DANGER) FontWeight.Bold else FontWeight.SemiBold,
                color = if (enabled) contentColor else contentColor.copy(alpha = 0.38f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Belirli ilerleme çubuğu: kesintisiz iz + dolu kısım. Material'ın varsayılan boşluğu ve uçtaki
 * noktası ince çubukta kopukluk gibi durduğu için kullanılmaz.
 */
@Composable
fun JawProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = JawColors.Accent,
    trackColor: Color = JawColors.SurfaceAccent
) {
    fun safeProgress(): Float = progress().let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) }
    Box(
        modifier = modifier
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(safeProgress(), 0f..1f) }
            .defaultMinSize(minHeight = 3.dp)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(color = trackColor, cornerRadius = radius)
                val fraction = safeProgress()
                if (fraction > 0f) {
                    drawRoundRect(
                        color = color,
                        size = Size((size.width * fraction).coerceAtLeast(size.height), size.height),
                        cornerRadius = radius
                    )
                }
            }
    )
}

@Composable
fun JawProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = JawColors.Accent,
    trackColor: Color = JawColors.SurfaceAccent
) {
    JawProgressBar(progress = { progress }, modifier = modifier, color = color, trackColor = trackColor)
}

/**
 * JAW Yuvarlak İkon Butonu
 * Tek odak hedefi, 44dp dokunma alanı, 20dp ikon. onOverlay = true olduğunda video üstü yarı şeffaf koyu zemin kullanır.
 */
@Composable
fun JawIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOverlay: Boolean = false,
    enabled: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }
    val backgroundColor = when {
        isFocused && onOverlay -> JawColors.Accent.copy(alpha = 0.24f)
        isFocused -> JawColors.SurfaceElevated
        onOverlay -> JawColors.OverlayPill
        else -> JawColors.Surface
    }
    val iconTint = when {
        isFocused -> JawColors.Accent
        onOverlay -> Color.White
        else -> JawColors.TextPrimary
    }

    Surface(
        shape = JawShapes.Pill,
        color = if (enabled) backgroundColor else backgroundColor.copy(alpha = 0.38f),
        border = if (!isFocused && !onOverlay) BorderStroke(0.75.dp, JawColors.Border) else null,
        modifier = modifier
            .size(JawSizes.IconButton)
            .then(
                if (enabled) {
                    Modifier.dpadFocusable(
                        shape = JawShapes.Pill,
                        focusedBorderColor = JawColors.FocusBorder,
                        onClick = onClick,
                        onFocusStateChange = { isFocused = it }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) iconTint else iconTint.copy(alpha = 0.38f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * JAW Seçim Çipi (Kategori, sekme ve filtreler için)
 * Tek odak hedefi; seçili olduğunda %18 vurgulu zemin ve vurgulu çerçeve/yazı.
 */
@Composable
fun JawChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }
    val backgroundColor = when {
        selected && isFocused -> JawColors.Accent.copy(alpha = 0.24f)
        selected -> JawColors.Accent.copy(alpha = 0.16f)
        isFocused -> JawColors.SurfaceElevated
        else -> JawColors.Surface
    }
    val borderColor = if (selected) JawColors.Accent.copy(alpha = 0.65f) else JawColors.Border
    val textColor = when {
        selected -> JawColors.Accent
        isFocused -> JawColors.TextPrimary
        else -> JawColors.TextSecondary
    }

    Surface(
        shape = JawShapes.Small,
        color = if (enabled) backgroundColor else backgroundColor.copy(alpha = 0.38f),
        border = if (!isFocused) BorderStroke(0.75.dp, borderColor) else null,
        modifier = modifier
            .defaultMinSize(minHeight = JawSizes.MinTouch)
            .then(
                if (enabled) {
                    Modifier.dpadFocusable(
                        shape = JawShapes.Small,
                        focusedBorderColor = JawColors.FocusBorder,
                        onClick = onClick,
                        onFocusStateChange = { isFocused = it }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (enabled) textColor else textColor.copy(alpha = 0.38f),
                fontSize = JawText.Secondary,
                fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * JAW Ayar / Anahtar Satırı
 * Başlık, açıklama ve Accent renkli Switch. Odak yalnızca satırdadır; tek OK basışında durum değişir.
 */
@Composable
fun JawSwitchRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        shape = JawShapes.Medium,
        color = if (isFocused) JawColors.SurfaceElevated else Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (enabled) {
                    Modifier.dpadFocusable(
                        shape = JawShapes.Medium,
                        focusedBorderColor = JawColors.FocusBorder,
                        onClick = { onCheckedChange(!checked) },
                        onFocusStateChange = { isFocused = it }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = title,
                    color = if (enabled) JawColors.TextPrimary else JawColors.TextMuted,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.SemiBold
                )
                if (!description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Caption
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.focusProperties { canFocus = false },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = JawColors.OnAccent,
                    checkedTrackColor = JawColors.Accent,
                    uncheckedThumbColor = JawColors.TextSecondary,
                    uncheckedTrackColor = JawColors.SurfaceVariant
                )
            )
        }
    }
}

/**
 * JAW Standart Bölüm Kartı
 * yüzey derinliği + Large (16dp) köşe + 1dp Border + 16dp iç boşluk.
 */
@Composable
fun JawSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .jawPanel(JawShapes.Large)
            .padding(16.dp),
        content = content
    )
}

/**
 * JAW Ortak Boş Durum
 * Ortalanmış ikon + başlık + kısa açıklama; isteğe bağlı tek düğme (TV'de kumandayla odaklanır).
 * Üstteki kutu boyutunu vermez: çağıran Box/Column içinde ortalar.
 */
@Composable
fun JawEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = JawColors.TextMuted,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = title,
            fontSize = JawText.SectionTitle,
            fontWeight = FontWeight.SemiBold,
            color = JawColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        if (message != null) {
            Text(
                text = message,
                fontSize = JawText.Body,
                color = JawColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(8.dp))
            JawButton(
                text = actionLabel,
                onClick = onAction,
                variant = JawButtonVariant.SECONDARY
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun JawComponentsPreview() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        JawButton(
            text = "Birincil Buton",
            icon = Icons.Default.PlayArrow,
            onClick = {}
        )
        JawButton(
            text = "İkincil Buton",
            variant = JawButtonVariant.SECONDARY,
            onClick = {}
        )
        JawButton(
            text = "Tehlike Butonu",
            variant = JawButtonVariant.DANGER,
            onClick = {}
        )
        JawButton(
            text = "Metin Butonu",
            variant = JawButtonVariant.TEXT,
            onClick = {}
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JawChoiceChip(label = "Seçili Çip", selected = true, onClick = {})
            JawChoiceChip(label = "Normal Çip", selected = false, onClick = {})
            JawIconButton(icon = Icons.Default.PlayArrow, contentDescription = null, onClick = {})
            JawIconButton(icon = Icons.Default.PlayArrow, contentDescription = null, onClick = {}, onOverlay = true)
        }
        JawSectionCard {
            JawSwitchRow(
                title = "Şifreli bağlantı",
                description = "Açıkken bağlantın şifrelenir.",
                checked = true,
                onCheckedChange = {}
            )
        }
    }
}
