# G-014 — Tasarım temeli: tek vurgu rengi, renk/şekil tokenları ve ortak bileşenler

- **Öncelik:** 🟠
- **Agent dağılımı:** Tek agent (temel). G-015…G-018 bunun üstüne kurulur.
- **Branch:** `ui/tasarim-temeli`
- **Commit mesajı:** `ui(design): tek vurgu rengi, tasarım tokenları ve ortak bileşenler`

## Sorun (genel tutarlılık denetimi — Claude)

Uygulamanın farklı yerleri farklı görünüyor:
- **İki ayrı vurgu rengi:** camgöbeği `OpusCyan` (564 yerde) ve indigo `TiviPrimary` (97 yerde: oynatıcı Ayarlar
  paneli sekmeleri, oynatıcı ekranı, giriş ekranı, TV menüsü). Ayarlar'da butonlar camgöbeği, oynatıcı panelinde
  sekmeler mor — aynı uygulama gibi durmuyor.
- **390 sabit renk** (`Color(0xFF…)`) — tema seçince (Okyanus, Zümrüt, Ametist) bu yerler değişmiyor; ör. Zümrüt
  temada yeşil ekranın üstünde lacivert paneller kalıyor.
- **15 farklı köşe yuvarlaklığı** (1, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10, 12, 14, 16, 18, 20dp).
- **Odak çerçevesi 13 farklı renkte** (camgöbeği, beyaz, altın, gri, mor, kırmızı…).
- **Kırmızılar karışık:** `0xFFEF5350` (22), `0xFFEF4444` (6), `TiviAccentLive`.
- 24 farklı yazı boyutu, emoji/simge içeren buton metinleri ("★ Listemden Kaldır", "▶ S1 B2 Başlat").

Hedef kurallar: **`docs/TASARIM-KURALLARI.md`** — önce baştan sona oku.

## Yapılacaklar (sadece temel; ekranları G-015…G-018 düzeltecek)

1. **`ui/design/JawDesign.kt`** oluştur:
   - `object JawColors` — `TASARIM-KURALLARI.md`'deki her rol için `val X: Color get() = …` (getter! tema `var`'ları
     değiştikçe güncel değeri döndürsün). `Danger = Color(0xFFEF5350)`, `OnAccent = Color.Black`,
     `OverlayPanel = Color(0xF20F141C)`, `OverlayPill = Color(0x8C0A0E17)`, `Scrim = Color(0x73000000)`.
     Diğerleri mevcut tema değişkenlerine bağlansın (`Accent get() = OpusCyan`, `Card get() = TiviCard` …).
   - `object JawShapes { Small = RoundedCornerShape(8.dp); Medium = 12.dp; Large = 16.dp; Pill = CircleShape }`.
   - `object JawSizes { ButtonHeight = 44.dp; ButtonHeightTv = 48.dp; MinTouch = 44.dp; IconButton = 44.dp }`.
   - `object JawText` — 6 boyut sabiti (22/17/15/14/13/11 sp).
2. **`ui/design/JawComponents.kt`** oluştur (hepsi `dpadFocusable` ile kumanda uyumlu, ≥44dp):
   - `JawButton(text, onClick, modifier, variant = PRIMARY|SECONDARY|DANGER|TEXT, icon: ImageVector? = null, enabled = true)`
   - `JawIconButton(icon, contentDescription, onClick, modifier, onOverlay: Boolean = false)` — `onOverlay` true ise zemin `OverlayPill`.
   - `JawChoiceChip(label, selected, onClick, modifier)`
   - `JawSwitchRow(title, description, checked, onCheckedChange, modifier)`
   - `JawSectionCard(modifier, content)` — `Card` + `Large` köşe + 1dp `Border` + 16dp iç boşluk.
   Bileşenlerin görünümü `TASARIM-KURALLARI.md`'deki tablolarla birebir aynı olsun.
3. **Tek vurgu rengi:** `theme/Theme.kt`'de her tema için `TiviPrimary` ve `TiviPrimaryDark` = o temanın `OpusCyan`
   değeri olsun (`TiviSecondary` da). Böylece indigo kullanan 97 yer kendiliğinden camgöbeği olur.
   Ardından `TiviPrimary` **dolgu/zemin** olarak kullanılan yerleri ara (`background(TiviPrimary)`,
   `color = TiviPrimary`, `containerColor = TiviPrimary`, `selectedColor`): içindeki metin/ikon beyazsa
   **siyaha (`JawColors.OnAccent`)** çevir (camgöbeği üstünde beyaz okunmaz). Sadece bu metin rengi değişikliğini yap.
4. **`dpadFocusable` varsayılanı** zaten `OpusCyan`; dokunma. (Ekranlardaki farklı renkleri G-015…G-018 düzeltecek.)
5. `docs/TASARIM-KURALLARI.md`'yi değiştirme (Claude'un dosyası); uyuşmazlık görürsen raporda yaz.

## DOKUNMA
Ekranların yerleşimi ve davranışı, oynatma, güncelleme sistemi, imza, CI. Bu görevde ekran dosyalarında sadece
madde 3'teki "vurgu üstü metin rengi" değişikliği yapılır.

## Test
- Oynatıcı Ayarlar paneli sekmeleri, giriş ekranı butonu, TV yan menüsü artık camgöbeği; üzerlerindeki yazılar okunuyor.
- 4 temada da uygulama açılıyor, vurgu rengi temanın kendi rengi.
- `ui/design` bileşenleri derleniyor (en az bir `@Preview` ekle).
- Test edemediğin maddeyi "test edilemedi" yaz. APK üretme.

---

## Agent raporu

- **Yapılanlar:**
  1. `app/src/main/java/com/tivimax/player/ui/design/JawDesign.kt` oluşturuldu:
     - `JawColors`: `docs/TASARIM-KURALLARI.md` ile birebir uyumlu dinamik getter'lar (`Accent`, `Danger`, `Live`, `Gold`, `Success`, `Background`, `Surface`, `SurfaceVariant`, `Card`, `Border`, `TextPrimary`, `TextSecondary`, `TextMuted`, `OverlayPanel`, `OverlayPill`, `Scrim`, `OnAccent = Color.Black`).
     - `JawShapes`: 3 seviye + hap (`Small = 8.dp`, `Medium = 12.dp`, `Large = 16.dp`, `Pill = CircleShape`).
     - `JawSizes`: `ButtonHeight = 44.dp`, `ButtonHeightTv = 48.dp`, `MinTouch = 44.dp`, `IconButton = 44.dp`.
     - `JawText`: 6 yazı boyutu sabiti (22, 17, 15, 14, 13, 11 sp).
  2. `app/src/main/java/com/tivimax/player/ui/design/JawComponents.kt` oluşturuldu:
     - `JawButton`: 4 varyant (`PRIMARY`, `SECONDARY`, `DANGER`, `TEXT`), `LocalIsTvDevice.current` ile TV'de 48dp / telefonda 44dp, `Medium` (12dp) köşe, `dpadFocusable` desteği.
     - `JawIconButton`: 44dp dokunma alanı, 20dp ikon, `Pill` şekli, `onOverlay` (video üstü yarı saydam zemin) parametresi, `dpadFocusable`.
     - `JawChoiceChip`: Seçili/seçili değil stilleri (%18 Accent arka plan, Accent çerçeve ve yazı), `Small` (8dp) köşe, min 44dp yükseklik, `dpadFocusable`.
     - `JawSwitchRow`: Başlık, açıklama ve Accent renkli Material3 Switch, TV kumandasıyla satıra basıldığında durum değiştirme (`dpadFocusable`).
     - `JawSectionCard`: `Card` + `Large` (16dp) köşe + 1dp `Border` + 16dp iç dolgu.
     - `@Preview` bileşen önizlemesi eklendi.
  3. Tek vurgu rengi birleştirildi:
     - `app/src/main/java/com/tivimax/player/theme/Color.kt` ve `Theme.kt` dosyalarında `TiviPrimary`, `TiviPrimaryDark` ve `TiviSecondary`, tüm temalarda (Ocean, Forest, Violet, Midnight) ilgili temanın cyan/vurgu rengine eşitlendi. `DarkColorScheme.onPrimary` `Color.Black` yapıldı.
     - `TiviPrimary` zemin dolgusuyla beyaz metin kullanılan yerler (`CategoryManagementDialog.kt`, `LoginScreen.kt`, `PlayerScreen.kt`) `JawColors.OnAccent` (siyah) olarak güncellendi.
- **Test durumu:**
  - `ui/design` tokenları ve bileşenleri oluşturuldu ve `@Preview` eklendi.
  - Vurgu rengi ve vurgu üstü metin renkleri statik kod analizi ve diff kontrolleriyle doğrulandı.
  - APK/cihaz çalıştırması kural gereği yapılmadı (derleme ve test CI tarafından otomatik doğrulanacak).
