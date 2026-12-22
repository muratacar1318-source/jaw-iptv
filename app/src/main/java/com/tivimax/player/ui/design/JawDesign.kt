package com.tivimax.player.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.theme.ActivePaletteHolder

/**
 * JAW IPTV Tasarım Tokenları (tek kaynak)
 */
object JawColors {
    // Vurgu (tek) - Birincil buton, seçili durum, kaydırıcı, anahtar, odak çerçevesi, ilerleme
    val Accent: Color get() = ActivePaletteHolder.current.brand
    val FocusBorder: Color get() = ActivePaletteHolder.current.brandStrong
    // Vurgu üstü metin - Vurgu renkli buton/çip içindeki yazı/ikon
    val OnAccent: Color get() = ActivePaletteHolder.current.onAccent

    // Durum renkleri
    val Danger: Color = Color(0xFFFF4B4B)
    val Live: Color get() = ActivePaletteHolder.current.live
    val Gold: Color get() = ActivePaletteHolder.current.gold
    // Yalnız altyazı rengi seçeneği: oynatıcıdaki mavi altyazıyla aynı ton
    val SubtitleBlue: Color = Color(0xFF40C4FF)
    // TV rehberi: oynayan kanal, şu anki saat çizgisi ve programın geçen kısmı
    val OnAir: Color get() = ActivePaletteHolder.current.onAir
    val Success: Color get() = ActivePaletteHolder.current.success

    // Arka plan / yüzey / kart / çerçeve
    val Background: Color get() = ActivePaletteHolder.current.canvas
    val BackgroundElevated: Color get() = ActivePaletteHolder.current.canvasElevated
    val Surface: Color get() = ActivePaletteHolder.current.surface
    val SurfaceElevated: Color get() = ActivePaletteHolder.current.surfaceElevated
    val SurfaceVariant: Color get() = ActivePaletteHolder.current.surfaceVariant
    val SurfaceAccent: Color get() = ActivePaletteHolder.current.surfaceAccent
    val Card: Color get() = ActivePaletteHolder.current.surfaceElevated
    val Border: Color get() = ActivePaletteHolder.current.border
    // Satır ayırıcı çizgi: çerçeveden de sönük, varlığı ancak aranınca fark edilir
    val Hairline: Color = Color(0x12FFFFFF)

    // Metin renkleri
    val TextPrimary: Color get() = ActivePaletteHolder.current.textPrimary
    val TextSecondary: Color get() = ActivePaletteHolder.current.textSecondary
    val TextMuted: Color get() = ActivePaletteHolder.current.textMuted

    // Video üstü katmanlar (yarı saydam gece camı)
    val OverlayPanel: Color get() = ActivePaletteHolder.current.overlayPanel
    val OverlayPill: Color get() = ActivePaletteHolder.current.overlayPill
    val Scrim: Color = Color(0x73000000)
}

/**
 * Köşe yuvarlaklığı tokenları (3 seviye + hap)
 */
object JawShapes {
    val Small = RoundedCornerShape(8.dp)   // Çip, küçük buton, liste satırı, rozet
    val Medium = RoundedCornerShape(12.dp) // Buton, giriş kutusu, kutucuk, afiş
    val Large = RoundedCornerShape(16.dp)  // Kart, panel, diyalog, alt sayfa
    val Hero = RoundedCornerShape(20.dp)   // Vitrin / büyük bilgi panelleri
    val Pill = CircleShape                 // Hap düğme grupları, yuvarlak ikon düğmesi
}

/**
 * Boyut tokenları (minimum dokunma alanları ve standart yükseklikler)
 */
object JawSizes {
    // Material: her dokunma hedefi en az 48dp
    val ButtonHeight = 48.dp
    val ButtonHeightTv = 48.dp
    val MinTouch = 48.dp
    val IconButton = 48.dp
    // Telefon ve tablette ekran kenarı: başlık, raf ve ızgara hep aynı hizadan başlar
    val ScreenEdge = 16.dp
}

/**
 * Yazı ölçeği tokenları (sp)
 */
object JawText {
    val ScreenTitle = 22.sp   // Ekran başlığı
    val SectionTitle = 17.sp  // Bölüm başlığı
    val BodyProminent = 15.sp // Vurgulu gövde
    val Body = 14.sp          // Gövde
    val Secondary = 13.sp     // İkincil
    val Caption = 11.sp       // Açıklama / rozet
}

/**
 * Tek geçişli, shader maliyetsiz sinematik obsidiyen arka plan.
 * Tam ekran gradyan ve parlama aşırı çizimini sıfırlayarak 60fps akıcılık sağlar.
 */
fun Modifier.jawBackdrop(): Modifier =
    background(ActivePaletteHolder.current.canvas)

/**
 * Tek geçişli tonal yüzey paneli ve ince 0.75dp çerçeve.
 */
fun Modifier.jawPanel(shape: Shape = JawShapes.Large): Modifier =
    clip(shape)
        .background(ActivePaletteHolder.current.surface, shape)
        .border(0.75.dp, ActivePaletteHolder.current.border, shape)

/**
 * G-076: Profil rozeti renkleri (6 renk; tek sabit renk istisnası). Harf rengi JawColors.OnAccent'tir.
 * Sıra: kehribar, yeşil, mavi, mor, kırmızı, gri.
 */
val ProfileColors: List<Color> = listOf(
    Color(0xFFE8A33D),
    Color(0xFF4CC38A),
    Color(0xFF5B9BF0),
    Color(0xFFC77DDB),
    Color(0xFFE8655A),
    Color(0xFF9AA0A6)
)
