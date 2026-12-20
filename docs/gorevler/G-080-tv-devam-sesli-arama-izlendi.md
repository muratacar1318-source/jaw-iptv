# G-080 — TV ana ekranında "Devam et", sesli arama, izlendi işareti

- **Öncelik:** 🟡 (küçük özellikler, 3 bölüm)
- **Agent dağılımı:** Tek agent, 3 bölüm (aynı branch, bölüm başına commit).
- **Branch:** `feat/tv-devam-sesli-arama-izlendi` (main'den aç)
- **Commit mesajları:** `feat(tv): ...`, `feat(arama): ...`, `feat(izlendi): ...`
- **Dokunulabilecek dosyalar** (`app/src/main/java/com/tivimax/player/` altına göre):
  - yeni `tv/WatchNextPublisher.kt`, `MainActivity.kt` (yalnız derin bağlantıyı karşılama), `AndroidManifest.xml` (yalnız gerekiyorsa intent filtresi)
  - `ui/MainViewModel.kt` (yalnız `saveWatchProgress` çevresine kanca ve derin bağlantıdan oynatma çağrısı)
  - `data/preferences/UserPreferences.kt` (yalnız izlendi işareti için yeni fonksiyonlar)
  - `ui/search/UniversalSearchScreen.kt`
  - `ui/vod/VodDetailScreen.kt`, `ui/series/SeriesDetailScreen.kt`
  - `app/build.gradle.kts` (yalnız `androidx.tvprovider:tvprovider` bağımlılığı) ve `gradle/libs.versions.toml` gerekiyorsa
  - Rapor: bu dosyanın en altı. `YAPILACAKLAR.md`'ye DOKUNMA (Claude günceller).

## Bölüm A — Android TV ana ekranı "Sıradaki" (Watch Next)
1. Yalnız TV cihazlarda (`PackageManager.FEATURE_LEANBACK`) çalışır; telefonda hiçbir şey yapmaz.
2. Film/bölüm izleme ilerlemesi kaydedildiğinde (`saveWatchProgress`) ve içerik %2–%88 arasındaysa Watch Next'e
   `TYPE_CONTINUE` olarak eklenir/güncellenir (başlık, afiş, son konum, süre). %88'i geçince (izlendi) kaldırılır.
   Bölümlerde tür `TYPE_TV_EPISODE`, başlık dizi adı, alt başlık "S1 · B3 · bölüm adı".
3. Kayıt kimliği: `internalProviderId = "vod:<streamId>"` / `"ep:<episodeId>"`; aynı içerik ikinci kez eklenmez, güncellenir.
   Yalnız bizim eklediklerimiz güncellenir/silinir. Sistem kullanıcı kaldırdıysa (`isBrowsable=false`) yeniden ekleme.
4. Tıklanınca uygulama açılır ve içerik **kaldığı yerden** oynar: derin bağlantı `jawiptv://watch/vod/<id>` /
   `jawiptv://watch/episode/<seriesId>/<episodeId>`. `MainActivity` `onCreate` ve `onNewIntent`'te karşılar; veri
   yüklenmemişse hazır olunca açar. Bulunamazsa sessizce ana ekranda kalır.
5. Arka planda (`Dispatchers.IO`), hata olursa `Log.w` ile yalnız sınıf adı; oynatmayı asla bekletmez. Profil veya
   oynatma listesi değişince eski listenin kayıtları silinir.
6. Ebeveyn kilitli kategorideki içerik Watch Next'e eklenmez.

## Bölüm B — Sesli arama düğmesi
1. `UniversalSearchScreen` arama kutusunun yanında mikrofon düğmesi (`Icons.Default.Mic`, `JawIconButton`).
2. `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, dil `tr-TR`, `rememberLauncherForActivityResult` ile. Sonuç arama kutusuna
   yazılır ve arama hemen çalışır.
3. Cihazda konuşma tanıma etkinliği yoksa (`resolveActivity == null`) düğme hiç gösterilmez.
4. TV'de kumandayla odaklanabilir; Android TV kumandasının mikrofon tuşu (`KEYCODE_SEARCH`/`KEYCODE_VOICE_ASSIST`) arama
   ekranındayken aynı işi yapar (yalnız bu ekranda).

## Bölüm C — Elle izlendi işareti
1. `UserPreferences`: `markWatched(id, durationMs)` (konum = süre; süre bilinmiyorsa 1/1 yazılır ki `isWatched` true olsun)
   ve `clearWatched(id)` (kaydı siler). Mevcut 500 kayıt sınırı korunur.
2. Film detayı: "İzlendi olarak işaretle" / "İzlenmedi yap" ikincil butonu (`JawButton SECONDARY`), duruma göre metin.
3. Dizi detayı, bölüm satırı: telefonda uzun basış, TV'de OK'a uzun basış → küçük menü (`İzlendi olarak işaretle` /
   `İzlenmedi yap`). Ayrıca sezon başlığının yanında "Sezonu izlendi yap" metin butonu.
4. İşaretlenince bölüm satırındaki izlendi göstergesi ve "Devam et" rafı anında güncellenir; Watch Next'ten de kalkar (A ile bağlantı).

## 🚫 DOKUNMA
`AutoUpdateManager`, imza ayarları, `keystore.properties`, `*.jks`, `.github/workflows/`, sürüm numarası. Release yapma.
Oynatıcı dosyaları (`player/`, `ui/player/`). Tasarım kuralları: `docs/TASARIM-KURALLARI.md` (sabit renk yok, tokenlar).

## Kontrol
- Gradle çalıştırma (CI derler). Branch'e push et, PR aç (gövde Türkçe, sonunda Claude Code satırı).
- Raporda: Watch Next'in hangi anda eklenip kaldırıldığı, derin bağlantının test edilip edilmediği (cihaz yoksa belirt).

## Agent raporu
_(Agent doldurur.)_
