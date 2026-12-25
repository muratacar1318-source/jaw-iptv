# JAW IPTV — Tasarım dili: Grafit

Karar: 9 Aralık 2026 (Claude, kullanıcının "soru sorma, bitir" talimatıyla). Değiştirmek istenirse yalnız
`theme/Color.kt` paleti ve bu dosya güncellenir; ekranlar token kullandığı için kendiliğinden uyar.

## Neden
Uygulama karanlık odada, kanepeden ya da 3 metreden TV'de kullanılıyor. Renkli vurgu yerine nötr grafit zemin ve
kırık beyaz vurgu: içerik (afiş, yayın) en renkli şey olur, arayüz geri çekilir. TV'de beyaz odak çerçevesi her
afişin üstünde görünür. Önceki lacivert + elektrik mavisi, hazır "yapay zekâ teması" görünümündeydi.

## Renk (theme/Color.kt — `AppThemes.ClassicBlue` = Standart, `AmoledBlack` = Saf siyah)
| Rol | Değer | Kullanım |
|---|---|---|
| Zemin | #0E0E10 (AMOLED: #000000) | Ekran arka planı |
| Yüzey / kart | #18181B / #1F1F23 / #27272C | Kart, liste satırı, panel |
| Vurgu (Accent) | #F2F1EE kırık beyaz | Birincil düğme zemini, seçili durum, ilerleme, kaydırıcı |
| Vurgu üstü (OnAccent) | #0E0E10 | Vurgu zeminindeki yazı/ikon — **beyaz yazı vurgu zeminine asla konmaz** |
| Odak (FocusBorder) | #FFFFFF | TV odak çerçevesi; beyaz dolgulu butonda içte koyu halka |
| Canlı | #FF4B4B | Yalnız "canlı" rozeti/noktası ve logodaki nokta |
| Puan / favori | #F2C14E | Yalnız yıldız, puan, favori |
| Şu an (OnAir) | #8AB8EA | Yalnız TV rehberi ve TV oynatıcısı: oynayan kanal, şimdiki saat çizgisi, programın geçen kısmı |
| Başarı | #4CC38A | Yalnız "aktif/başarılı" |
| Metin | #F4F4F2 / #A9A9A6 / #717170 | Başlık / açıklama / pasif |

## Marka
- Logo: kalın yuvarlak uçlu **J** + sağ üstte kırmızı "yayında" noktası (`drawable/ic_launcher_foreground.xml`).
- Kelime markası: "JAW" (uygulama içinde yazı; TV afişi `drawable/tv_banner.xml`).
- Yıldız/parıltı amblemleri, gradyan yazı, neon renkler kullanılmaz.

## Kurallar (docs/TASARIM-KURALLARI.md ile birlikte)
- Tek belirgin ana eylem: beyaz dolgu düğme. İkincil: yüzey zemin + ince çerçeve.
- Dokunma hedefi en az 48dp. Yazı sp; TV'de bir kademe büyük.
- Başlık üstü küçük etiket (eyebrow) yok. Kart içinde kart yok.
- Video üstündeki karartmalar ve oynatıcı denetimleri siyah/beyaz saydamlık kullanabilir (token dışı serbest).
