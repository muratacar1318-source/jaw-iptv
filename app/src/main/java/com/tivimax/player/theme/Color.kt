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
    val onAir: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val overlayPanel: Color,
    val overlayPill: Color
)

object AppThemes {
    // 1. STANDART — Grafit (varsayılan; bkz. DESIGN.md)
    val ClassicBlue = JawPalette(
        id = "MIDNIGHT",
        canvas = Color(0xFF0E0E10),
        canvasElevated = Color(0xFF141416),
        surface = Color(0xFF18181B),
        surfaceElevated = Color(0xFF1F1F23),
        surfaceVariant = Color(0xFF27272C),
        surfaceAccent = Color(0xFF303036),
        border = Color(0x1FFFFFFF),
        brand = Color(0xFFF2F1EE),
        brandStrong = Color(0xFFFFFFFF),
        onAccent = Color(0xFF0E0E10),
        live = Color(0xFFFF4B4B),
        success = Color(0xFF4CC38A),
        gold = Color(0xFFF2C14E),
        onAir = Color(0xFF8AB8EA),
        textPrimary = Color(0xFFF4F4F2),
        textSecondary = Color(0xFFA9A9A6),
        textMuted = Color(0xFF717170),
        overlayPanel = Color(0xEB0E0E10),
        overlayPill = Color(0xC214141A)
    )

    // 2. AMOLED SİYAH: aynı tema, saf siyah zemin (OLED ekranlarda ve karanlık odada)
    val AmoledBlack = ClassicBlue.copy(
        id = "AMOLED",
        canvas = Color(0xFF000000),
        canvasElevated = Color(0xFF0A0A0B),
        surface = Color(0xFF0F0F11),
        surfaceElevated = Color(0xFF161618),
        surfaceVariant = Color(0xFF1E1E21),
        surfaceAccent = Color(0xFF27272B),
        overlayPanel = Color(0xEB000000),
        overlayPill = Color(0xC20A0A0B)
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
