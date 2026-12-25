# JAW IPTV — Tasarım kuralları (tek kaynak)

Bu dosya uygulamanın görsel dilidir. Yeni ekran/buton yazan veya düzelten her agent buna uyar.
Kod karşılığı: `ui/design/JawDesign.kt` (tokenlar) ve `ui/design/JawComponents.kt` (hazır bileşenler) — G-014'te oluşturulur.

## Renkler (tema ile değişir — sabit `Color(0x...)` YAZMA)

| Rol | Token | Nerede |
|---|---|---|
| Vurgu (tek) | `JawColors.Accent` | Birincil buton, seçili durum, kaydırıcı, anahtar, odak çerçevesi, ilerleme |
| Vurgu üstü metin | `JawColors.OnAccent` (siyah) | Vurgu renkli buton/çip içindeki yazı/ikon |
| Tehlike | `JawColors.Danger` | Çıkış, sil, hata |
| Canlı | `JawColors.Live` (= `TiviAccentLive`) | SADECE "canlı" rozeti/noktası |
| Puan / favori | `JawColors.Gold` (= `TiviGold`) | SADECE yıldız, puan, favori |
| Başarı | `JawColors.Success` (= `TiviGreen`) | SADECE "aktif/başarılı" durumları |
| Arka plan / yüzey / kart / çerçeve | `JawColors.Background/Surface/SurfaceVariant/Card/Border` | Ekran, kart, liste öğesi |
| Metin | `JawColors.TextPrimary/TextSecondary/TextMuted` | Başlık / açıklama / pasif |
| Video üstü panel | `JawColors.OverlayPanel` (%95 opak koyu) | Oynatıcıdaki yan/alt paneller |
| Video üstü hap/düğme zemini | `JawColors.OverlayPill` (%55 opak koyu) | Oynatıcıdaki yüzen düğmeler, üst hap |
| Video karartma | `JawColors.Scrim` (siyah %45) ve gradyanlar için `Color.Black.copy(alpha=…)` serbest | Panel arkası, alt/üst gölge |

İndigo (`TiviPrimary`) ayrı bir vurgu rengi DEĞİLDİR; vurgu her yerde aynıdır.

## Köşe yuvarlaklığı (3 seviye + hap)

| Seviye | Değer | Kullanım |
|---|---|---|
| `JawShapes.Small` | 8dp | Çip, küçük buton, liste satırı, rozet |
| `JawShapes.Medium` | 12dp | Buton, giriş kutusu, kutucuk, afiş |
| `JawShapes.Large` | 16dp | Kart, panel, diyalog, alt sayfa (üst köşeler) |
| `JawShapes.Pill` | %50 | Hap düğme grupları, yuvarlak ikon düğmesi (`CircleShape`) |

İnce ilerleme çubukları (1–3dp) bu kuralın dışındadır.

## Butonlar

| Tür | Görünüm | Bileşen |
|---|---|---|
| Birincil | Dolgu `Accent`, yazı `OnAccent`, kalın | `JawButton(variant = PRIMARY)` |
| İkincil | Zemin `SurfaceVariant`, 1dp `Border`, yazı `TextPrimary` | `JawButton(variant = SECONDARY)` |
| Tehlike | Dolgu `Danger`, yazı beyaz | `JawButton(variant = DANGER)` |
| Metin | Zemin yok, yazı `Accent` | `JawButton(variant = TEXT)` |
| İkon | Yuvarlak, 44dp dokunma alanı, ikon 20–22dp | `JawIconButton` |

Yükseklik: telefon 44dp, TV 48dp. Köşe `Medium`. Buton metni cümle düzeninde ("Şimdi güncelle").

## Seçim (çip / segment / radyo satırı)
- Seçili: zemin `Accent` %18, 1dp `Accent` çerçeve, yazı `Accent` kalın.
- Seçili değil: zemin `SurfaceVariant`, 1dp `Border`, yazı `TextSecondary`.
- Bileşen: `JawChoiceChip`. Anahtar (switch): `JawSwitchRow` (başlık + açıklama + `Switch` vurgu renginde).

## Odak (TV kumandası)
- Her odaklanabilir öğe: 2dp çerçeve (afişte 3dp), öğenin kendi köşesiyle. Öğe odakta BÜYÜMEZ; büyüyünce kenarı kırpılıp kesik görünür.
- Liste ve menü satırı (ana menü, gruplar, kategoriler): çerçeve yerine `Accent` dolgu + `OnAccent` yazı (`TvListRow`).
- Altın, gri odak çerçevesi KULLANMA. `Accent` dolgulu butonda (ör. "Devam et") açık çerçeve görünmez; yerine butonun içine koyu halka çizilir: `dpadFocusable(isAccentFilled = true)` ya da `Modifier.jawInvertedFocusRing(shape)`.
- Yuvarlak köşeli kartın içindeki odaklanabilir satır kartın kenarına yapışmaz: en az 4dp iç boşluk, satır köşesi bir basamak küçük (kart `Large` → satır `Medium`). Yapışırsa kartın köşesi odak çerçevesini keser.
- Ekrana sığmayabilecek buton sırası alt satıra iner (`FlowRow`); yarım görünen buton bırakılmaz.
- Tuş sesi yalnız `LocalKeySoundMode` ayarıyla çalınır (`playKeyClick`, `playKeyMove`); doğrudan `playSoundEffect` çağrılmaz.

## Hafif kip
- Bütün animasyonların süresi `JawMotionScale` ile 0 olur; yeni animasyon için ayrıca koşul yazılmaz.
- Bulanıklık, giriş geçişi gibi ağır çizimler `LocalLightMode.current` ile kapatılır.

## Yazı ölçeği (sp)
22 ekran başlığı · 17 bölüm başlığı · 15 vurgulu gövde · 14 gövde · 13 ikincil · 11 açıklama/rozet.
Arada kalan değerleri (10.5, 11.5, 12.5, 13.5, 16, 18…) en yakın basamağa yuvarla; oynatıcıdaki büyük saat/sayılar hariç.

## Dil ve metin
- "Sen" dili, kısa ve sade ("Bağlantını kontrol et").
- Başlık/buton/seçenek: sadece ilk harf büyük. Kategori/sekme adları: kelime başları büyük olabilir. TÜMÜ BÜYÜK HARF yok.
- Teknik terim yok (Buffer, Decoder, VOD, PiP, HTTPS, Kodek…). Sunucu adresi/URL hiçbir metinde yok.
- Buton metninde emoji veya ★ ☆ ▶ gibi simge yok — gerekiyorsa `Icon` kullan. (Rozetlerde 🌙 gibi tek simge serbest.)
- "&" yerine "ve"; "[Önerilen]" yerine "(önerilen)"; sayı ile birim arasında boşluk ("5 sn").
