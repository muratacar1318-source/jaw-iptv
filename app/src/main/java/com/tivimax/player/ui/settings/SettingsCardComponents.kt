package com.tivimax.player.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tivimax.player.theme.JawPalette
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.LocalKeySoundMode
import com.tivimax.player.ui.design.jawInvertedFocusRing
import com.tivimax.player.ui.design.playKeyClick
import com.tivimax.player.ui.design.playKeyMove
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

/**
 * Tek odak + tek tıklama hedefli (Android TV D-Pad & dokunmatik) temel ayar etkileşim yüzeyi.
 * Animasyon ve kalıcı graphicsLayer olmadan anlık ton geçişi + keskin odak çerçevesi sunar (60fps akıcı kaydırma).
 */
@Composable
fun SettingsSingleFocusSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = JawShapes.Medium,
    containerColor: Color = Color.Transparent,
    focusedContainerColor: Color = JawColors.SurfaceElevated,
    border: BorderStroke? = null,
    focusedBorderColor: Color = JawColors.Accent,
    @Suppress("UNUSED_PARAMETER") focusedScale: Float = 1.03f,
    role: Role? = null,
    // Zemini vurgu rengi olan düğmede beyaz çerçeve görünmez; koyu halka çizilir
    isAccentFilled: Boolean = false,
    content: @Composable (isFocused: Boolean) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isTv = LocalIsTvDevice.current
    val view = LocalView.current
    val keySound = LocalKeySoundMode.current
    val showsInvertedRing = isFocused && enabled && isAccentFilled
    val bgColor = when {
        !enabled -> containerColor.copy(alpha = if (containerColor == Color.Transparent) 0f else 0.45f)
        isFocused -> focusedContainerColor
        else -> containerColor
    }
    val activeBorder = if (showsInvertedRing) {
        null
    } else if (isFocused && enabled) {
        BorderStroke(2.dp, focusedBorderColor)
    } else {
        border
    }

    Surface(
        shape = shape,
        color = bgColor,
        border = activeBorder,
        modifier = modifier
            .clip(shape)
            .then(if (showsInvertedRing) Modifier.jawInvertedFocusRing(shape) else Modifier)
            .onFocusChanged {
                if (isTv && it.isFocused && !isFocused) view.playKeyMove(keySound)
                isFocused = it.isFocused
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = role,
                onClick = {
                    if (isTv) view.playKeyClick(keySound)
                    onClick()
                }
            )
    ) {
        content(isFocused)
    }
}

/** Ayar satırlarının yazısı: TV'de uzaktan okunsun diye bir basamak büyük. */
private object SettingsType {
    val title: TextUnit
        @Composable get() = if (LocalIsTvDevice.current) JawText.BodyProminent else JawText.Body
    val subtitle: TextUnit
        @Composable get() = if (LocalIsTvDevice.current) JawText.Secondary else JawText.Caption
}

/** Satır başındaki simge kutusu; satır odaktayken dolar, hangi satırda olunduğu uzaktan da seçilir. */
@Composable
private fun SettingsIconTile(icon: ImageVector, isFocused: Boolean, customTint: Color? = null) {
    val isTv = LocalIsTvDevice.current
    Box(
        modifier = Modifier
            .size(if (isTv) 38.dp else 32.dp)
            .clip(JawShapes.Small)
            .background(
                when {
                    customTint != null -> customTint.copy(alpha = 0.14f)
                    isFocused -> JawColors.Accent
                    else -> JawColors.SurfaceVariant
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                customTint != null -> customTint
                isFocused -> JawColors.OnAccent
                else -> JawColors.TextSecondary
            },
            modifier = Modifier.size(if (isTv) 21.dp else 18.dp)
        )
    }
}

/** Satırın o anki değeri: TV'de hap içinde, telefonda düz yazı. */
@Composable
private fun SettingsRowValue(text: String, isFocused: Boolean, modifier: Modifier = Modifier) {
    val isTv = LocalIsTvDevice.current
    Text(
        text = text,
        color = if (isFocused || isTv) JawColors.TextPrimary else JawColors.TextSecondary,
        fontSize = JawText.Secondary,
        fontWeight = if (isTv) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = if (isTv) {
            modifier
                .clip(JawShapes.Pill)
                .background(if (isFocused) JawColors.SurfaceAccent else JawColors.SurfaceVariant)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        } else modifier
    )
}

/**
 * Sağ içerik paneli ve bölüm başlığı.
 */
@Composable
fun SettingsSectionHeader(
    title: String,
    description: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(JawShapes.Medium)
                    .background(JawColors.SurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = JawColors.Accent,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.ScreenTitle,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Dikey telefon alt sayfaları için yerel üst geri çubuğu ("← Oynatıcı").
 */
@Composable
fun SettingsMobileTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SettingsSingleFocusSurface(
                onClick = onBack,
                shape = JawShapes.Pill,
                containerColor = Color.Transparent,
                focusedContainerColor = JawColors.SurfaceElevated,
                role = Role.Button,
                modifier = Modifier.size(JawSizes.MinTouch)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Geri",
                        tint = JawColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
        }
        HorizontalDivider(
            color = JawColors.Hairline,
            thickness = 0.5.dp
        )
    }
}

/**
 * Dikey telefon alt sayfaları için geri hapı (geriye dönük uyumluluk için korunur).
 */
@Composable
fun SettingsBackPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsSingleFocusSurface(
        onClick = onClick,
        shape = JawShapes.Pill,
        containerColor = JawColors.Surface,
        focusedContainerColor = JawColors.SurfaceElevated,
        border = BorderStroke(0.75.dp, JawColors.Border),
        focusedBorderColor = JawColors.Accent,
        role = Role.Button,
        modifier = modifier.defaultMinSize(minHeight = 40.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Geri",
                tint = JawColors.Accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = JawColors.TextPrimary,
                fontSize = JawText.Body,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Sol menü kategori satırı (Yatay / Android TV): açık bölüm tonlu zemin + 3dp vurgu çubuğu.
 * TV'de odaktaki satır öteki TV menüleri gibi dolar ([TvListRow] ile aynı dil).
 */
@Composable
fun SettingsRailItem(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    valueSummary: String = ""
) {
    val isTv = LocalIsTvDevice.current
    SettingsSingleFocusSurface(
        onClick = onClick,
        shape = JawShapes.Medium,
        containerColor = if (selected) JawColors.Accent.copy(alpha = 0.14f) else Color.Transparent,
        focusedContainerColor = when {
            isTv -> JawColors.Accent
            selected -> JawColors.Accent.copy(alpha = 0.22f)
            else -> JawColors.SurfaceElevated
        },
        border = null,
        focusedBorderColor = JawColors.Accent,
        role = Role.Tab,
        modifier = modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
    ) { isFocused ->
        val isFilled = isTv && isFocused
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .clip(JawShapes.Pill)
                    .background(
                        when {
                            !selected -> Color.Transparent
                            isFilled -> JawColors.OnAccent
                            else -> JawColors.Accent
                        }
                    )
            )
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    isFilled -> JawColors.OnAccent
                    selected || isFocused -> JawColors.Accent
                    else -> JawColors.TextSecondary
                },
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                color = when {
                    isFilled -> JawColors.OnAccent
                    selected || isFocused -> JawColors.TextPrimary
                    else -> JawColors.TextSecondary
                },
                fontSize = SettingsType.title,
                fontWeight = if (selected || isFilled) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (valueSummary.isNotBlank()) {
                Text(
                    text = valueSummary,
                    color = if (isFilled) JawColors.OnAccent.copy(alpha = 0.7f) else JawColors.TextMuted,
                    fontSize = SettingsType.subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .widthIn(max = 76.dp)
                )
            }
        }
    }
}

/**
 * Dikey telefon görünümü için gruplanabilir kategori liste satırı.
 */
@Composable
fun SettingsCategoryListItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    valueSummary: String = "",
    inGroup: Boolean = false
) {
    SettingsSingleFocusSurface(
        onClick = onClick,
        shape = if (inGroup) JawShapes.Medium else JawShapes.Large,
        containerColor = if (inGroup) Color.Transparent else JawColors.Surface,
        focusedContainerColor = JawColors.SurfaceElevated,
        border = if (inGroup) null else BorderStroke(0.75.dp, JawColors.Border),
        focusedBorderColor = JawColors.Accent,
        role = Role.Button,
        modifier = modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsIconTile(icon = icon, isFocused = isFocused)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.BodyProminent,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = JawColors.TextMuted,
                        fontSize = JawText.Caption,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (valueSummary.isNotBlank()) {
                Text(
                    text = valueSummary,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 104.dp)
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = JawColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Satır kartın kenarına yapışmaz: yapışınca kartın yuvarlak köşesi odak çerçevesini keser (iç köşe = 16 - 4 = 12dp). */
private val SettingsCardInset = 4.dp

/**
 * gruplanmış ayar kartı:
 * Üstte sakin bölüm etiketi + altında temiz yüzey kartı (iç satırlar çerçevesiz, 0.5dp ince ayırıcıyla bölünür).
 */
@Composable
fun SettingsGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (title.isNotBlank() || !subtitle.isNullOrBlank()) {
            Column(
                modifier = Modifier.padding(horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        color = if (LocalIsTvDevice.current) JawColors.TextSecondary else JawColors.TextMuted,
                        fontSize = SettingsType.subtitle,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() }
                    )
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Surface(
            shape = JawShapes.Large,
            color = JawColors.Surface,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SettingsCardInset),
                content = content
            )
        }
    }
}

/**
 * Gruplanmış ayar kartı içindeki satırlar arasında ince 0.5dp ayırıcı çizgi.
 */
@Composable
fun SettingsGroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp),
        color = JawColors.Hairline,
        thickness = 0.5.dp
    )
}

/**
 * TEK ODAK HEDEFLİ anahtar (Switch) satırı.
 * Switch bileşeni odaklanamaz (`onCheckedChange = null`, `canFocus = false`);
 * tüm satır tek bir OK/dokunuş ile anında açılıp kapanır.
 */
@Composable
fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    SettingsSingleFocusSurface(
        onClick = { if (enabled) onCheckedChange(!checked) },
        enabled = enabled,
        shape = JawShapes.Medium,
        containerColor = Color.Transparent,
        focusedContainerColor = JawColors.SurfaceElevated,
        focusedBorderColor = JawColors.Accent,
        role = Role.Switch,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) {
                SettingsIconTile(icon = icon, isFocused = isFocused)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    color = if (enabled) JawColors.TextPrimary else JawColors.TextMuted,
                    fontSize = SettingsType.title,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = JawColors.TextSecondary,
                        fontSize = SettingsType.subtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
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
                    uncheckedTrackColor = JawColors.SurfaceVariant,
                    uncheckedBorderColor = JawColors.Border
                )
            )
        }
    }
}

/**
 * Seçim diyaloğunu açan değer satırı:
 * Solda ikon (opsiyonel) + başlık + tek satır açıklama, sağda sakin değer metni + ok ikonu.
 */
@Composable
fun SettingsValueRow(
    title: String,
    subtitle: String,
    valueText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    SettingsSingleFocusSurface(
        onClick = onClick,
        enabled = enabled,
        shape = JawShapes.Medium,
        containerColor = Color.Transparent,
        focusedContainerColor = JawColors.SurfaceElevated,
        focusedBorderColor = JawColors.Accent,
        role = Role.Button,
        modifier = modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) {
                SettingsIconTile(icon = icon, isFocused = isFocused)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    color = if (enabled) JawColors.TextPrimary else JawColors.TextMuted,
                    fontSize = SettingsType.title,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = JawColors.TextSecondary,
                        fontSize = SettingsType.subtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (valueText.isNotBlank()) {
                SettingsRowValue(text = valueText, isFocused = isFocused, modifier = Modifier.widthIn(max = 220.dp))
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = JawColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Tek tıklamalı aksiyon satırı (örn. Güncelleme kontrolü, Bağlantı testi, Önbellek temizle, PIN değiştir).
 */
@Composable
fun SettingsActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accentColor: Color = JawColors.Accent,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    trailingBadge: String? = null
) {
    val isCustomAccent = accentColor != JawColors.Accent
    SettingsSingleFocusSurface(
        // İş sürerken tıklama yok sayılır ama satır odakta kalır (TV'de odak kaybolmasın)
        onClick = { if (!isLoading) onClick() },
        enabled = enabled,
        shape = JawShapes.Medium,
        containerColor = Color.Transparent,
        focusedContainerColor = JawColors.SurfaceElevated,
        focusedBorderColor = JawColors.Accent,
        role = Role.Button,
        modifier = modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) {
                SettingsIconTile(icon = icon, isFocused = isFocused, customTint = accentColor.takeIf { isCustomAccent })
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    color = when {
                        !enabled -> JawColors.TextMuted
                        accentColor == JawColors.Danger -> JawColors.Danger
                        else -> JawColors.TextPrimary
                    },
                    fontSize = SettingsType.title,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = JawColors.TextSecondary,
                        fontSize = SettingsType.subtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when {
                isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = JawColors.Accent,
                        strokeWidth = 2.dp
                    )
                }
                !trailingBadge.isNullOrBlank() -> {
                    Text(
                        text = trailingBadge,
                        color = accentColor,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = JawColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Salt okunur bilgi satırı (Hesabım ve Hakkında grupları için).
 */
@Composable
fun SettingsInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = JawColors.TextPrimary
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = JawColors.TextSecondary,
            fontSize = SettingsType.title,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = SettingsType.title,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * TEK ODAK HEDEFLİ standart aksiyon butonu.
 */
@Composable
fun SettingsActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: JawButtonVariant = JawButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false
) {
    val isTv = LocalIsTvDevice.current
    val minHeight = if (isTv) JawSizes.ButtonHeightTv else JawSizes.ButtonHeight

    val containerColor = when (variant) {
        JawButtonVariant.PRIMARY -> JawColors.Accent
        JawButtonVariant.SECONDARY -> JawColors.SurfaceVariant
        JawButtonVariant.DANGER -> JawColors.Danger
        JawButtonVariant.DANGER_QUIET -> JawColors.SurfaceVariant
        JawButtonVariant.TEXT -> Color.Transparent
    }
    val focusedContainer = when (variant) {
        JawButtonVariant.PRIMARY -> JawColors.FocusBorder
        JawButtonVariant.SECONDARY -> JawColors.SurfaceElevated
        JawButtonVariant.DANGER -> JawColors.Danger
        JawButtonVariant.DANGER_QUIET -> JawColors.SurfaceElevated
        JawButtonVariant.TEXT -> JawColors.Accent.copy(alpha = 0.14f)
    }
    val contentColor = when (variant) {
        JawButtonVariant.PRIMARY -> JawColors.OnAccent
        JawButtonVariant.SECONDARY -> JawColors.TextPrimary
        JawButtonVariant.DANGER -> Color.White
        JawButtonVariant.DANGER_QUIET -> JawColors.Danger
        JawButtonVariant.TEXT -> JawColors.Accent
    }
    val restingBorder = when (variant) {
        JawButtonVariant.SECONDARY, JawButtonVariant.DANGER_QUIET -> BorderStroke(0.75.dp, JawColors.Border)
        else -> null
    }
    val focusedBorder = when (variant) {
        JawButtonVariant.DANGER -> Color.White
        else -> JawColors.Accent
    }
    val effectiveEnabled = enabled && !isLoading

    SettingsSingleFocusSurface(
        // İş sürerken tıklama yok sayılır ama düğme odakta kalır (TV'de odak kaybolmasın)
        onClick = { if (!isLoading) onClick() },
        enabled = enabled,
        shape = JawShapes.Medium,
        containerColor = containerColor,
        focusedContainerColor = focusedContainer,
        border = restingBorder,
        focusedBorderColor = focusedBorder,
        isAccentFilled = variant == JawButtonVariant.PRIMARY,
        role = Role.Button,
        modifier = modifier.defaultMinSize(minHeight = minHeight)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = contentColor,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (effectiveEnabled) contentColor else contentColor.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = if (effectiveEnabled) contentColor else contentColor.copy(alpha = 0.45f),
                fontSize = JawText.Body,
                fontWeight = if (variant == JawButtonVariant.PRIMARY || variant == JawButtonVariant.DANGER) {
                    FontWeight.Bold
                } else {
                    FontWeight.SemiBold
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * TEK ODAK HEDEFLİ yuvarlak ikon butonu (44dp dokunma alanı).
 */
@Composable
fun SettingsIconActionButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = JawColors.Accent,
    enabled: Boolean = true,
    isLoading: Boolean = false
) {
    SettingsSingleFocusSurface(
        // İş sürerken tıklama yok sayılır ama düğme odakta kalır (TV'de odak kaybolmasın)
        onClick = { if (!isLoading) onClick() },
        enabled = enabled,
        shape = CircleShape,
        containerColor = JawColors.SurfaceVariant,
        focusedContainerColor = JawColors.SurfaceElevated,
        border = BorderStroke(0.75.dp, JawColors.Border),
        focusedBorderColor = JawColors.Accent,
        role = Role.Button,
        modifier = modifier.size(JawSizes.IconButton)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = JawColors.Accent,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = if (enabled) tint else JawColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * TEK ODAK HEDEFLİ seçim çipi (Altyazı boyutu/rengi, Sunucu seçimi vb.).
 */
@Composable
fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatchColor: Color? = null,
    enabled: Boolean = true
) {
    SettingsSingleFocusSurface(
        onClick = onClick,
        enabled = enabled,
        shape = JawShapes.Small,
        containerColor = if (selected) JawColors.Accent.copy(alpha = 0.16f) else JawColors.SurfaceVariant,
        focusedContainerColor = if (selected) JawColors.Accent.copy(alpha = 0.24f) else JawColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) JawColors.Accent else JawColors.Border),
        focusedBorderColor = JawColors.Accent,
        role = Role.RadioButton,
        modifier = modifier
            .defaultMinSize(minHeight = JawSizes.MinTouch)
            .semantics { this.selected = selected }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (swatchColor != null) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(0.5.dp, JawColors.Border, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                color = if (selected) JawColors.Accent else JawColors.TextSecondary,
                fontSize = JawText.Secondary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * TEK ODAK HEDEFLİ açıklamalı seçim kartı (Canlı TV düzeni, Cihaz türü vb.).
 */
@Composable
fun SettingsOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactVertical: Boolean = false
) {
    SettingsSingleFocusSurface(
        onClick = onClick,
        shape = JawShapes.Medium,
        containerColor = if (selected) JawColors.Accent.copy(alpha = 0.12f) else JawColors.SurfaceVariant.copy(alpha = 0.65f),
        focusedContainerColor = if (selected) JawColors.Accent.copy(alpha = 0.20f) else JawColors.SurfaceElevated,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 0.75.dp,
            color = if (selected) JawColors.Accent else JawColors.Border
        ),
        focusedBorderColor = JawColors.Accent,
        role = Role.RadioButton,
        modifier = modifier.semantics { this.selected = selected }
    ) {
        if (compactVertical) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) JawColors.Accent else JawColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = JawColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        color = if (selected) JawColors.Accent else JawColors.TextPrimary,
                        fontSize = JawText.Body,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = description,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) JawColors.Accent else JawColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        color = if (selected) JawColors.Accent else JawColors.TextPrimary,
                        fontSize = JawText.Body,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = description,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * 8 tema paletini mimari mini ekran önizlemesi olarak gösteren TEK ODAK HEDEFLİ tema kartı.
 */
@Composable
fun SettingsThemePreviewCard(
    label: String,
    palette: JawPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsSingleFocusSurface(
        onClick = onClick,
        shape = JawShapes.Medium,
        containerColor = if (selected) JawColors.Accent.copy(alpha = 0.12f) else JawColors.SurfaceVariant.copy(alpha = 0.6f),
        focusedContainerColor = if (selected) JawColors.Accent.copy(alpha = 0.20f) else JawColors.SurfaceElevated,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 0.75.dp,
            color = if (selected) JawColors.Accent else JawColors.Border
        ),
        focusedBorderColor = JawColors.Accent,
        role = Role.RadioButton,
        modifier = modifier.semantics { this.selected = selected }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Mini Ekran Önizlemesi
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(JawShapes.Small)
                    .background(palette.canvas)
                    .border(0.75.dp, palette.border, JawShapes.Small)
                    .padding(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .width(16.dp)
                            .fillMaxHeight()
                            .clip(JawShapes.Small)
                            .background(palette.surface)
                            .padding(3.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(JawShapes.Pill)
                                .background(palette.brand)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(JawShapes.Pill)
                                .background(palette.surfaceVariant)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(JawShapes.Pill)
                                .background(palette.surfaceVariant)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .clip(JawShapes.Small)
                                .background(palette.surfaceElevated)
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.5f)
                                    .fillMaxHeight()
                                    .clip(JawShapes.Pill)
                                    .background(palette.brand)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(JawShapes.Small)
                                    .background(palette.surfaceElevated)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(JawShapes.Small)
                                    .background(palette.surfaceVariant)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(palette.brand)
                    )
                    Text(
                        text = label,
                        color = if (selected) JawColors.Accent else JawColors.TextPrimary,
                        fontSize = JawText.Caption,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/**
 * Tek seçimli ayar diyaloğu seçeneği.
 */
data class SettingsChoiceItem<T>(
    val value: T,
    val label: String,
    val description: String? = null
)

/**
 * Tek seçimli ayar diyaloğu:
 * Kumanda ile açıldığında aktif seçeneğe odaklanır, 1 OK ile seçer ve kapatır.
 */
@Composable
fun <T> SettingsSelectionDialog(
    title: String,
    subtitle: String? = null,
    options: List<SettingsChoiceItem<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val initialFocusRequester = remember { FocusRequester() }
    val selectedIndex = remember(options, selectedValue) {
        options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (initialFocusRequester.requestFocusSafely()) break
            }
        }
        Surface(
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth(0.9f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                }

                Surface(
                    shape = JawShapes.Medium,
                    color = JawColors.Surface,
                    border = BorderStroke(0.75.dp, JawColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            // Yuvarlak köşe satırın odak çerçevesini kesmesin
                            .padding(4.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        options.forEachIndexed { index, item ->
                            val isSelected = item.value == selectedValue
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    color = JawColors.Hairline,
                                    thickness = 0.5.dp
                                )
                            }
                            SettingsSingleFocusSurface(
                                onClick = {
                                    onSelect(item.value)
                                    onDismiss()
                                },
                                shape = JawShapes.Small,
                                containerColor = if (isSelected) JawColors.Accent.copy(alpha = 0.12f) else Color.Transparent,
                                focusedContainerColor = if (isSelected) JawColors.Accent.copy(alpha = 0.22f) else JawColors.SurfaceElevated,
                                border = null,
                                focusedBorderColor = JawColors.Accent,
                                role = Role.RadioButton,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (index == selectedIndex) Modifier.focusRequester(initialFocusRequester) else Modifier)
                                    .semantics { selected = isSelected }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 50.dp)
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = item.label,
                                            color = if (isSelected) JawColors.Accent else JawColors.TextPrimary,
                                            fontSize = JawText.Body,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                        if (!item.description.isNullOrBlank()) {
                                            Text(
                                                text = item.description,
                                                color = JawColors.TextSecondary,
                                                fontSize = JawText.Caption,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = JawColors.Accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    SettingsActionButton(
                        text = "Kapat",
                        variant = JawButtonVariant.SECONDARY,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}
