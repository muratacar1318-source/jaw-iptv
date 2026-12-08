# G-016 — TV ekranlarını tasarım kurallarına uydur

- **Öncelik:** 🟢
- **Agent dağılımı:** Tek agent. (G-015, G-016, G-017, G-018 **farklı klasörlere** dokunur; G-014 bittikten sonra
  istenirse 4 ayrı agent'a paralel verilebilir.)
- **Branch:** `ui/tv-tasarim-uyumu`
- **Commit mesajı:** `ui(tv): TV ekranları tasarım kurallarına uyduruldu`
- **Ön koşul:** G-014 (tasarım temeli) main'de olmalı. Değilse YAPMA, raporla, dur.

## Kapsam — SADECE şu dosyalar
ui/tv/**

Ekranlar: TV ana ekranı, yan menü, TV oynatıcı katmanı, EPG ızgarası.

## Yapılacaklar
Önce `docs/TASARIM-KURALLARI.md`'yi oku. Kapsamdaki dosyalarda:

1. **Renk:** Sabit `Color(0xFF…)` / `Color(0x…)` değerlerini `JawColors` tokenlarıyla değiştir (tema ile değişsin).
   Video üstü karartma/gradyanlar (`Color.Black.copy(alpha=…)`, `Brush.verticalGradient` siyah tonları) kalabilir.
   Kırmızılar: canlı rozet → `JawColors.Live`; çıkış/sil/hata → `JawColors.Danger`.
2. **Vurgu:** Seçili/aktif/birincil öğelerde `OpusCyan` veya `JawColors.Accent` dışındaki vurgu renklerini
   (indigo, mor `0xFFA855F7`, `NeonCyan`, sabit `0xFF00E5FF`) `JawColors.Accent` yap. Altın sadece yıldız/puan/favori.
3. **Köşe:** `RoundedCornerShape(x.dp)` değerlerini 8/12/16 ölçeğine (`JawShapes`) yuvarla:
   ≤6 → Small (8), 10–14 → Medium (12), ≥16 → Large (16); yuvarlak düğmeler `CircleShape`. 1–3dp ilerleme çubukları hariç.
4. **Odak:** `focusedBorderColor` her yerde `JawColors.Accent` (birincil dolgu butonda beyaz serbest).
5. **Butonlar/seçimler:** Davranışı ve yerleşimi aynı kalacak şekilde, doğrudan karşılığı olan yerlerde
   `JawButton` / `JawIconButton` / `JawChoiceChip` / `JawSwitchRow` / `JawSectionCard` kullan.
   Karşılığı birebir değilse en azından renk/köşe/yükseklik kurallarını uygula; zorlama.
6. **Yazı:** `fontSize` değerlerini 22/17/15/14/13/11 ölçeğine yuvarla (oynatıcıdaki büyük saat/sayılar hariç).
7. **Metin:** Bu kapsamda gördüğün metinleri `TASARIM-KURALLARI.md` "Dil ve metin" kuralına uydur
   ("siz" → "sen" dili, emojili buton metinleri → Icon, TÜMÜ BÜYÜK HARF → normal). Raporda değişen metinleri listele.

## DOKUNMA
Kapsam dışı dosyalar, davranış/iş mantığı, gezinme, odak SIRASI ve `FocusRequester` bağlantıları, oynatma,
güncelleme sistemi, imza, CI. `ui/design/*` ve `theme/*` dosyalarını değiştirme (eksik görürsen raporla).

## Test
- Kapsamdaki her ekranı aç: düzen aynı, sadece renk/köşe/yazı tutarlı.
- Zümrüt ve Ametist temalarında da ekranlar temaya uyuyor (eski sabit lacivert paneller kalmadı).
- TV/kumanda: odak çerçevesi her yerde aynı camgöbeği.
- Test edemediğin maddeyi "test edilemedi" yaz. APK üretme.

---

## Agent raporu

- **Yapılan değişiklikler:**
  - `ui/tv/TvNavigationRail.kt`:
    - Sabit renkler (`Color(0xFF0F172A)`, `Color(0xFF1E293B)`, `OpusCyan`, vb.) `JawColors.Background`, `JawColors.Surface`, `JawColors.Accent`, `JawColors.Border` ve `JawColors.Text*` ile değiştirildi.
    - Şekiller `JawShapes.Small` ve `JawShapes.Pill` ile değiştirildi.
    - Tipografi `JawText.Secondary` ve `JawText.Caption` ile güncellendi.
  - `ui/tv/TvEpgGridScreen.kt`:
    - Sabit lacivert ve koyu arka planlar (`Color(0xFF0A0E14)`, `Color(0xFF10141D)`, `Color(0xFF161F2E)`, `Color(0xFF1E2638)`) `JawColors.Background`, `JawColors.Surface`, `JawColors.Card`, `JawColors.Border` ile değiştirildi.
    - Canlı rozeti `JawColors.Live`, vurgu renkleri `JawColors.Accent` yapıldı.
    - Köşe yuvarlaklıkları `JawShapes.Small` ve `JawShapes.Medium` ile hizalandı.
    - Odak çerçeveleri `JawColors.Accent` yapıldı.
    - Başlıklar ve metinler ("KANALLAR" -> "Kanallar", "Canlı yayın", vb.) büyük harflerden arındırıldı, `JawText` tokenları uygulandı.
  - `ui/tv/TvPlayerOverlay.kt`:
    - Yarı saydam paneller `JawColors.OverlayPanel`, pill butonları `JawColors.OverlayPill`, kenarlıklar `JawColors.Border`, kart arka planları `JawColors.SurfaceVariant` ile güncellendi.
    - Buffering indikatörü, vurgulu metinler ve odak kenarlıkları `JawColors.Accent` yapıldı.
    - `TechBadge` bileşeni `JawShapes.Small`, `JawColors.Accent` ve `JawColors.Border` ile güncellendi.
    - Başlık ve metinler düzeltildi ("TIVIMATE YARI SAYDAM REHBER" -> "Rehber", "SES & ALTYAZI AYARLARI" -> "Ses ve altyazı ayarları", "Buffer" -> "Tampon", vb.).
  - `ui/tv/TvTiviMateScreen.kt`:
    - Kategori sütunu, kanal listesi ve sağ panel (mini player / EPG kartı) `JawColors` (`Background`, `Surface`, `Card`, `Border`, `Accent`, `Live`), `JawShapes` (`Small`, `Medium`) ve `JawText` (`ScreenTitle`, `Secondary`, `Caption`) ile uyarlandı.
    - Numaratör Zapper overlay'i `JawColors.Accent`, `JawColors.OnAccent`, `JawShapes.Medium` ile uyarlandı.
    - Başlıklar sadeleştirildi ("CANLI TV REHBERİ" -> "Canlı TV", "SIRADAKİ PROGRAMLAR" -> "Sıradaki programlar", "CANLI ÖNİZLEME" -> "Canlı önizleme").
- **Değiştirilen dosyalar:**
  - `app/src/main/java/com/tivimax/player/ui/tv/TvNavigationRail.kt`
  - `app/src/main/java/com/tivimax/player/ui/tv/TvEpgGridScreen.kt`
  - `app/src/main/java/com/tivimax/player/ui/tv/TvPlayerOverlay.kt`
  - `app/src/main/java/com/tivimax/player/ui/tv/TvTiviMateScreen.kt`
  - `docs/gorevler/G-016-tv-tasarim-uyumu.md`
  - `YAPILACAKLAR.md`
- **Test ve doğrulama:**
  - `./gradlew compileDebugKotlin` çalıştırıldı: BUILD SUCCESSFUL (48s).
  - Görsel ve D-Pad kumanda davranışı fiziksel TV/emülatörde test edilemedi (derleme seviyesinde doğrulandı, APK üretilmedi).
- **Karşılaşılan sorunlar / Notlar:**
  - Kapsam dışındaki hiçbir dosyaya dokunulmadı. İş mantığı, oynatma ve `FocusRequester` hiyerarşisi korundu.
