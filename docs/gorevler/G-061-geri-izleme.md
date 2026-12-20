# G-061 — Geri izleme: rehberde geçmiş programa tıklayıp izleme

- **Öncelik:** 🟢 (büyük özellik)
- **Agent dağılımı:** Tek agent. **Ön koşul:** G-060 main'e alınmış olmalı (`epg_programs` tablosu ve
  `live_streams.tvArchiveDuration` sütunu orada geliyor).
- **Branch:** `feat/geri-izleme` (main'den aç)
- **Commit mesajı:** `feat(canlı): arşivi olan kanallarda geçmiş programlar izlenebiliyor`
- **Değişecek dosyalar (yollar `app/src/main/java/com/tivimax/player/` altına göre):**
  - `data/repository/XtreamRepository.kt` — yalnızca yeni `buildCatchupUrl(...)` ve sunucu saat dilimi okuma
  - `data/epg/CatchupUrl.kt` (yeni, saf yardımcı)
  - `ui/tv/TvEpgGridScreen.kt`, `ui/live/` altında telefon kanal detayı/program listesi (hangisi programları gösteriyorsa)
  - `ui/MainViewModel.kt` / ilgili `ui/vm/*` — yalnızca "geçmiş programı oynat" çağrısı
  - `ui/player/PlayerScreen.kt` ve `ui/tv/TvPlayerOverlay.kt` — **yalnızca** geri izleme rozeti ve "Canlıya dön" düğmesi
  - yeni test `app/src/test/java/com/tivimax/player/data/epg/CatchupUrlTest.kt`
  - rapor ve `YAPILACAKLAR.md`'de G-061 satırı

## Neden
Sunucu kanal listesinde `tv_archive` (1/0) ve `tv_archive_duration` (gün) gönderiyor; uygulama bunları okuyor ama hiç
kullanmıyor. Türkiye'de IPTV kullanıcılarının en çok aradığı özellik: kaçırılan maçı/diziyi rehberden açıp izlemek.

## Çözüm
1. **Adres (Xtream):** `{sunucu}/timeshift/{kullanıcı}/{şifre}/{süreDakika}/{YYYY-MM-DD:HH-MM}/{streamId}.ts`
   - Başlangıç saati **sunucunun saat diliminde** yazılır: `player_api.php` yanıtındaki `server_info.timezone`
     (`XtreamServerInfo.timezone`, ör. "Europe/Istanbul"). Yoksa cihaz saat dilimi.
   - `süreDakika` = programın süresi (dakika, yukarı yuvarla) + 5 dk pay.
   - Saf fonksiyon: `CatchupUrl.build(server, user, pass, streamId, startMs, endMs, serverZone): String`.
   - TS açılmazsa aynı adresin `.m3u8` biçimini dene (mevcut `playWithFallbacks` listesine iki adres ver).
2. **Hangi programlar:** kanal `tvArchive == 1` ve program `endMs < şimdi` ve `startMs >= şimdi - tvArchiveDuration gün`.
   Rehberde bu programlar küçük bir "geri sar" ikonu (`Icons.Default.History`, `TextSecondary`) ile işaretlenir;
   arşivi olmayan geçmiş programlar soluk ve tıklanamaz kalır.
3. **Oynatma:** OK/dokunma → oynatıcı `isLive = false` gibi davranır (sarma çubuğu programın süresi kadar, ileri/geri
   sarılabilir). Oynatıcıda üstte "Geri izleme" rozeti (`JawColors.Accent`, "Canlı" rozeti DEĞİL) ve **"Canlıya dön"**
   düğmesi → aynı kanalın canlı yayınını açar. TV'de düğme kumandayla odaklanabilir.
4. Geri izleme içeriği "izleme ilerlemesi"ne ve "son izlenenler"e yazılmaz (geçici içerik).
5. Takılma bekçisi (G-058) film/dizi kuralıyla çalışır (oynatıcı `isLiveStream = false` gördüğü için ek iş yok) — raporda doğrula.
6. Metinler: "Geri izleme", "Canlıya dön", "Bu program için arşiv yok". "Catch-up", "timeshift" arayüzde geçmez.

## Test (`CatchupUrlTest.kt`)
- İstanbul diliminde 13 Kasım 2026 20:00–21:45 programı → `…/110/2026-11-13:20-00/123.ts` (105 + 5 dk).
- Sunucu dilimi UTC, cihaz İstanbul → saat 17-00 yazılır.
- `timezone` boş → cihaz dilimi.
- Arşiv penceresi dışı (tvArchiveDuration = 1 gün, 3 gün önceki program) → uygun değil.

## 🚫 DOKUNMA
- G-060'ın indirme/ayrıştırma kodu, Room şeması (bu görevde geçiş yok).
- Oynatıcıda rozet ve "Canlıya dön" dışındaki her şey (`TiviPlayerManager`'a dokunma; adres listesiyle mevcut `play` çağrılır).
- `AutoUpdateManager`, imza ayarları, `.github/workflows/`. Sürüm numarası. Release yapma.

## Kontrol
- `./gradlew :app:testDebugUnitTest` (BelowNormal, pencere açmadan) → geçmeli.
- Elle deneme gerekli (arşivli bir kanalda dünkü programı aç, sar, "Canlıya dön"). Cihaz yoksa raporda belirt;
  Claude kullanıcıdan deneme ister. Raporda: sağlayıcıda kaç kanalın `tvArchive = 1` olduğu (veritabanından sayım).

## Agent raporu
**Durum:** Tamamlandı, PR açıldı (G-060 / PR #77 üzerine kurulu; önce o birleştirilmeli). Branch: `feat/geri-izleme`.

**Yapılanlar**
- `data/epg/CatchupUrl.kt` (yeni, saf): `build(server, user, pass, streamId, startMs, endMs, serverZone, extension = "ts"): String`,
  `durationMinutes` (süre yukarı yuvarlanır + 5 dk), `resolveZone` (boş/tanınmayan dilim → cihaz dilimi),
  `isAvailable(tvArchive, tvArchiveDurationDays, startMs, endMs, nowMs)`.
- `XtreamRepository`: `buildCatchupUrl(streamId, startMs, endMs, serverZone): List<String>` (TS, sonra m3u8 → `playWithFallbacks`)
  ve `getServerTimezone()` (`player_api.php` → `server_info.timezone`, hesap başına bir kez okunur, okunamazsa null → cihaz dilimi).
- `MainViewModel`: `catchupSession`, `isCatchupAvailable`, `loadPastPrograms` (TV ızgarası için son 6 saatin bitmiş programları,
  veritabanından), `archiveProgramsFor` (telefon listesi), `playCatchup`, `returnToLiveFromCatchup`. Geri izleme `isLive = false`
  açılır; `recordRecentChannel` çağrılmaz, `saveWatchProgress` geri izlenen kanal için yazmaz (son izlenenler / ilerleme temiz kalır).
  `playVod` / `playSeriesEpisode` oturumu temizler.
- **TV** (`TvEpgGridScreen`): "-3 saat" ile geçmişe gidilince bitmiş programlar yüklenir; arşivden izlenebilenler `History` ikonu
  (`TextSecondary`) ile tam opak, OK → doğrudan geri izleme. Arşivsiz geçmiş programlar soluk; OK'ta "Bu program için arşiv yok"
  bildirimi çıkar, açılmaz.
- **Telefon** (`LiveTvScreen` program alt sayfası): bitmiş ve arşivli programda "Geri izle" düğmesi; arşivsizse "Bu program için arşiv
  yok". Arşivli kanalda alt sayfada "Geri izleme" listesi (en yenisi üstte, dokun → oynat).
- **Oynatıcı** (`PlayerScreen`, yalnız üst çubuk): başlığın üstünde `JawColors.Accent` "Geri izleme" rozeti, sağ üstte kumandayla
  odaklanabilen "Canlıya dön" düğmesi. Telefonda canlı oynatıcı aynı ekranın yerine açılır; TV'de canlı yayın tam ekran TV
  oynatıcısında (`isLive = true` → `TvPlayerOverlay`) açılır. `TvPlayerOverlay.kt`'ye değişiklik gerekmedi: geri izleme canlı
  olmadığı için TV'de de film oynatıcısı yolundan geçer, rozet ve düğme orada.
- Takılma bekçisi (G-058): `StallPolicy.timeoutMs(isLive = false, …)` film/dizi kuralı uygulanıyor; oynatıcı
  `playWithFallbacks(isLive = false)` ile açıldığı için ek iş yok (kod okunarak doğrulandı). `TiviPlayerManager`'a dokunulmadı.

**Test:** `:app:testDebugUnitTest` geçti (154 test, 0 hata; `CatchupUrlTest` 8/8: İstanbul 20:00–21:45 → `…/110/2026-11-13:20-00/123.ts`,
sunucu UTC → `17-00`, boş/null/tanınmayan dilim → cihaz dilimi, m3u8 biçimi, yuvarlama, 1 günlük pencere dışı program uygun değil,
arşivsiz kanal ve bitmemiş program uygun değil).

**Sınır / dikkat:** G-060 rehberi veritabanında yalnız son 6 saati tutuyor (`EpgRepository.PAST_WINDOW_MS`, bu görevde dokunulmadı).
Bu yüzden arşiv 3–7 gün olsa da şimdilik yalnız son 6 saatin programları seçilebilir. "Dünkü maç" için ayrı bir görevde geçmiş pencere
büyütülmeli (ör. 3 gün) ya da kanal başına sunucunun tam program listesi kullanılmalı.

**Elle deneme:** Cihaz yok, yapılmadı. `tvArchive = 1` kanal sayısı veritabanından sayılamadı (cihaz/veritabanı yok).
Denenecekler: arşivli kanalda rehberde "-3 saat" → geçmiş programda OK, sarma çubuğuyla ileri/geri, "Canlıya dön" (TV ve telefon);
sunucu dilimi farklıysa başlangıç saatinin doğru düştüğü; TS açılmazsa m3u8'e geçiş; ilerleme/son izlenenlere yazılmadığı.
