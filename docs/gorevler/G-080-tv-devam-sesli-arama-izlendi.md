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
**Durum:** Tamamlandı (3 commit, Gradle çalıştırılmadı; derlemeyi CI yapar). Cihazda test edilmedi (cihaz yok).

### A — TV "Sıradaki" (Watch Next)
- Yeni `tv/WatchNextPublisher.kt`. `androidx.tvprovider` yerine çerçevenin kendi `android.media.tv.TvContract.WatchNextPrograms`
  API'si kullanıldı (minSdk 26 ile zaten mevcut; sütun ve sabitler SDK 36 `android.jar` üzerinden doğrulandı). Böylece yeni
  bağımlılık gerekmedi, `build.gradle.kts` / `libs.versions.toml` değişmedi.
- Yalnız `FEATURE_LEANBACK` olan cihazda çalışır; telefonda her çağrı hemen döner.
- **Ne zaman eklenir/güncellenir:** `saveWatchProgress` (oynatıcı 15 sn'de bir ve çıkışta çağırır) sonrasında, içerik %2–%88
  arasındaysa `WATCH_NEXT_TYPE_CONTINUE` olarak eklenir ya da güncellenir (başlık, afiş, son konum, süre, son etkileşim zamanı).
  Sağlayıcıya aynı içerik için en fazla 30 sn'de bir yazılır. **Ne zaman kaldırılır:** %88 geçilince, elle izlendi/izlenmedi
  yapılınca, içerik kilitli kategorideyse. Kullanıcı ana ekrandan kaldırdıysa (`browsable = 0`) tekrar eklenmez.
- Kimlik `vod:<id>` / `ep:<episodeId>`; sorgu yalnız uygulamanın kendi kayıtlarını döndürür. Bölümde tür `TYPE_TV_EPISODE`, başlık dizi
  adı, alt başlık "S1 · B3 · bölüm adı"; görsel bölüm resmi (16:9) yoksa dizi kapağı (2:3).
- Film mi bölüm mü ayrımı: oynatıcı ekranı açıldığı anda (`currentPlayingEpisode` ile) kaydedilir; bölümün dizi kimliği dizi bilgisi
  önbelleğinden bulunur. Bulunamazsa o bölüm Watch Next'e eklenmez (oynatma etkilenmez).
- Liste/profil değişince (`aktifListe|profil` anahtarı) bizim bütün kayıtlarımız silinir.
- Derin bağlantı `jawiptv://watch/vod/<id>` ve `jawiptv://watch/episode/<seriesId>/<episodeId>`; `MainActivity.onCreate`
  (yalnız ilk oluşturmada) ve `onNewIntent` karşılar. `MainViewModel.openWatchDeepLink` giriş + ana ekran + profil seçimi hazır olana
  kadar (en çok 2 dk) bekler, sonra kaldığı yerden oynatır. Bölümde önce dizi detayı açılır, sonra bölüm oynar (geri tuşu detaya döner).
  Bulunamazsa / kilitliyse sessizce kalır.
- Manifest: `VIEW` + `jawiptv://watch` intent filtresi; Android 11+ görünürlüğü için `<queries>` (konuşma tanıma ve `android.media.tv`).

### B — Sesli arama
- Arama kutusunun sağında `JawIconButton(Icons.Default.Mic)`; `RecognizerIntent` (`tr-TR`), `rememberLauncherForActivityResult`.
  Sonuç kutuya yazılır, arama hemen çalışır ve son aramalara eklenir. Konuşma tanıma yoksa düğme gizli.
- Bu ekranda `KEYCODE_SEARCH` / `KEYCODE_VOICE_ASSIST` sesli aramayı açar.

### C — Elle izlendi
- `UserPreferences.markWatched(id, durationMs)` (süre yoksa 1/1) ve `clearWatched(id)`; 500 kayıt sınırı mevcut kayıt yoluyla korunur.
- `MainViewModel.setWatched` / `setEpisodesWatched` (aynı zamanda Watch Next'ten kaldırır).
- Film detayı: TV/geniş ekranda eylem satırında, telefonda ikincil satırın altında `JawButton SECONDARY`.
- Dizi detayı: bölüme uzun basış (TV'de OK uzun) → küçük menü; bölüm başlığının yanında "Sezonu izlendi yap" metin butonu.
  Bütün sezon zaten izlendiyse buton "Sezonu izlenmedi yap" olur (makul ek, geri almak için).

### Denenmesi gerekenler / riskler
- Gerçek Android TV'de: film/bölüm izleyip çıkınca Sıradaki satırında görünmesi, tıklayınca kaldığı yerden açılması (soğuk ve sıcak başlatma).
- Bazı TV'lerde `KEYCODE_VOICE_ASSIST` sistem tarafından yakalanır, uygulamaya hiç gelmeyebilir; ekrandaki düğme yine çalışır.
- Ebeveyn kilidi açıkken izlenen +18 içerik Watch Next'e girer; kilit sonra kapanırsa kayıt bir sonraki kayda kadar kalır.
- Bölüm menüsü kapanınca TV'de odağın aynı bölüme dönmesi kontrol edilmeli.
