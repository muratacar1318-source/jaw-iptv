package com.tivimax.player.theme

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * JAW IPTV Renk Paleti (Sinematik derinlik ve anlık reaktif tema desteği)
 */
data class JawPalette(
    val id: String,
    val canvas: Color,
    val canvasElevated: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceVariant: Color,
    val surfaceAccent: Color,
    val border: Color,
    val brand: Color,
    val brandStrong: Color,
    val onAccent: Color,
    val live: Color,
    val success: Color,
    val gold: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val overlayPanel: Color,
    val overlayPill: Color
)

object AppThemes {
    // 1. STANDART (varsayılan)
    val ClassicBlue = JawPalette(
        id = "MIDNIGHT",
        canvas = Color(0xFF090C11),
        canvasElevated = Color(0xFF0D1118),
        surface = Color(0xFF121720),
        surfaceElevated = Color(0xFF181F2B),
        surfaceVariant = Color(0xFF212B3B),
        surfaceAccent = Color(0xFF283447),
        border = Color(0x1FFFFFFF),
        brand = Color(0xFF4DA3FF),
        brandStrong = Color(0xFF8AC4FF),
        onAccent = Color(0xFF041120),
        live = Color(0xFFFF5C61),
        success = Color(0xFF4FD39A),
        gold = Color(0xFFFFC766),
        textPrimary = Color(0xFFF4F6FA),
        textSecondary = Color(0xFFA8B3C5),
        textMuted = Color(0xFF6B778C),
        overlayPanel = Color(0xEB0B0F16),
        overlayPill = Color(0xC20E141D)
    )

    // 2. AMOLED SİYAH: aynı tema, saf siyah zemin (OLED ekranlarda ve karanlık odada)
    val AmoledBlack = ClassicBlue.copy(
        id = "AMOLED",
        canvas = Color(0xFF000000),
        canvasElevated = Color(0xFF05080D),
        surface = Color(0xFF0B1018),
        surfaceElevated = Color(0xFF121924),
        surfaceVariant = Color(0xFF192231),
        surfaceAccent = Color(0xFF212C3E),
        overlayPanel = Color(0xEB080C12),
        overlayPill = Color(0xC2080C12)
    )

    fun forName(themeName: String?): JawPalette = when (themeName?.trim()?.uppercase()) {
        "AMOLED" -> AmoledBlack
        else -> ClassicBlue // Kaldırılan eski temalar da varsayılana düşer
    }

    // Eski referans uyumluluğu için
    val MidnightPrimary get() = ClassicBlue.brand
    val MidnightCyan get() = ClassicBlue.brand
    val MidnightBackground get() = ClassicBlue.canvas
    val MidnightSurface get() = ClassicBlue.surface
    val MidnightCard get() = ClassicBlue.surfaceElevated
    val MidnightCardDark get() = ClassicBlue.surfaceVariant
    val MidnightCardBorder get() = ClassicBlue.border
    val MidnightAccentLive get() = ClassicBlue.live
}

object ActivePaletteHolder {
    private val state: MutableState<JawPalette> = mutableStateOf(AppThemes.ClassicBlue)
    var current: JawPalette
        get() = state.value
        set(value) {
            state.value = value
        }
}

fun contentInkFor(color: Color): Color = if (color.luminance() > 0.179f) Color(0xFF041120) else Color.White

// Reaktif global renk referansları (tüm eski ekranlarla %100 uyumlu + tema değişince anında güncellenir)
val TiviGold: Color get() = ActivePaletteHolder.current.gold
val TiviGreen: Color get() = ActivePaletteHolder.current.success
val TiviTextPrimary: Color get() = ActivePaletteHolder.current.textPrimary
val TiviTextSecondary: Color get() = ActivePaletteHolder.current.textSecondary
val TiviTextMuted: Color get() = ActivePaletteHolder.current.textMuted

val TiviBackground: Color get() = ActivePaletteHolder.current.canvas
val TiviSurface: Color get() = ActivePaletteHolder.current.surface
val TiviSurfaceVariant: Color get() = ActivePaletteHolder.current.surfaceVariant
val TiviCard: Color get() = ActivePaletteHolder.current.surfaceElevated
val TiviCardBorder: Color get() = ActivePaletteHolder.current.border

val TiviPrimary: Color get() = ActivePaletteHolder.current.brand
val TiviPrimaryDark: Color get() = ActivePaletteHolder.current.brand
val TiviSecondary: Color get() = ActivePaletteHolder.current.brandStrong
val TiviAccentLive: Color get() = ActivePaletteHolder.current.live
val TiviCardDark: Color get() = ActivePaletteHolder.current.surfaceVariant

val TiviOverlayDark: Color get() = ActivePaletteHolder.current.overlayPanel
val TiviGlassmorphism: Color get() = ActivePaletteHolder.current.overlayPill
