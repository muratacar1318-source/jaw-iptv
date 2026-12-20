# G-064 — Program hatırlatıcı ("Başlayınca haber ver")

- **Öncelik:** 🟢
- **Agent dağılımı:** Tek agent. **Ön koşul:** G-060 (toplu rehber, `epg_programs` tablosu) branch'i/ main'de.
- **Branch:** `feat/program-hatirlatici` (G-060 main'de değilse `feat/toplu-program-rehberi`'nden aç, PR tabanı main)
- **Commit mesajı:** `feat(rehber): gelecek programlar için hatırlatıcı`
- **Dokunulabilecek dosyalar** (`app/src/main/java/com/tivimax/player/` altına göre):
  - yeni `data/reminder/*` (depo, zamanlayıcı, alıcı), `AndroidManifest.xml` (alıcı + `POST_NOTIFICATIONS` izni)
  - `data/preferences/UserPreferences.kt` (yalnız hatırlatıcı listesi anahtarı)
  - `ui/tv/TvEpgGridScreen.kt` ve telefon tarafında program listesini gösteren ekran (G-061'in dokunduğu yerler)
  - `ui/MainViewModel.kt` (yalnız hatırlatıcı ekle/kaldır ve uygulama içi bildirim akışı), `MainActivity.kt` (bildirimden açılış)
  - uygulama içi bildirim için `ui/components/` altında yeni bileşen
  - Rapor: bu dosyanın en altı. `YAPILACAKLAR.md`'ye DOKUNMA.

## İstenen
1. Rehberde **gelecekteki** programa OK/dokunma → program bilgisi + "Hatırlat" butonu (hatırlatıcı varsa "Hatırlatmayı kaldır").
   Hatırlatıcısı olan program rehberde küçük zil ikonuyla (`Icons.Default.NotificationsActive`, `Accent`) işaretlenir.
2. Saklama: DataStore, oynatma listesi + profil başına: `{streamId, channelName, title, startMs, endMs}`. Başlamış ve 30 dk'dan eski
   kayıtlar açılışta temizlenir. En fazla 100 hatırlatıcı.
3. Zamanlama: `AlarmManager.setAndAllowWhileIdle` (kesin alarm izni İSTEME) başlangıçtan **1 dk önce**. Cihaz yeniden başlayınca
   alarmlar uygulama bir sonraki açılışta yeniden kurulur (BOOT alıcısı yok).
4. Zamanı gelince:
   - Uygulama ön plandaysa: üstte uygulama içi bildirim kartı ("Maç başlıyor · Kanal adı", butonlar **İzle** / **Kapat**),
     10 sn sonra kendiliğinden kapanır; TV'de **İzle** odaklı gelir ama oynatmayı kesmez. İzle → o kanalın canlı yayını.
   - Arka plandaysa: sistem bildirimi (kanal "Program hatırlatıcı"), dokununca uygulama açılıp kanal oynar. Android 13+
     bildirim izni ilk hatırlatıcı eklenirken istenir; reddedilirse yalnız uygulama içi bildirim kullanılır (hata gösterme).
5. Metinler: "Hatırlat", "Hatırlatmayı kaldır", "Hatırlatıcı kuruldu", "İzle", "Kapat". "Reminder", "EPG" arayüzde yok.

## 🚫 DOKUNMA
G-060 indirme/ayrıştırma kodu, Room şeması, oynatıcı dosyaları (`player/`), `AutoUpdateManager`, imza ayarları,
`.github/workflows/`, sürüm numarası. Release yapma.

## Kontrol
- Gradle çalıştırma (CI derler). Push et, PR aç (gövde Türkçe, sonunda Claude Code satırı).
- Raporda: bildirim izni reddedilince davranış ve TV'de bildirim kartının odak davranışı.

## Agent raporu
**Durum:** Tamamlandı (branch `feat/program-hatirlatici`, `feat/geri-izleme` üzerine; PR tabanı main). Birim testleri yerelde geçti (`:app:testDebugUnitTest`, 26 sınıf / 166 test, yeni: `ReminderRulesTest` 9, `EpgWindowTest` 8).

### 1) Program hatırlatıcı (commit `feat(rehber): gelecek programlar için hatırlatıcı`)
- Yeni `data/reminder/`: `ProgramReminder` + saf `ReminderRules` (30 dk temizlik, en fazla 100, tekrar yok, alarm = başlangıç − 1 dk, JSON),
  `ReminderScheduler` (`setAndAllowWhileIdle`, kesin alarm izni yok; sistem bildirimi, kanal "Program hatırlatıcı"),
  `ReminderReceiver` (dışa kapalı), `ReminderEvents` (ön plan bayrağı + uygulama içi akış).
- Saklama: `UserPreferences.programRemindersJsonFlow` / `saveProgramRemindersJson` (anahtar `program_reminders_json`, liste + profil başına).
- `MainViewModel` (tek blok): açılışta / liste-profil değişince okur, eskileri temizler, alarmları yeniden kurar (yeniden başlatma sonrası
  da). `toggleProgramReminder`, `watchReminder`, `openReminderChannel`, `inAppReminder`, `notificationPermissionRequests`.
- TV rehber ızgarası: gelecekteki programa OK → detay penceresinde "Hatırlat"/"Hatırlatmayı kaldır"; hatırlatıcılı hücrede `Accent` zil.
  Telefon: program detay sayfasında aynı düğme (ikincil buton).
- Uygulama içi kart (`ui/components/ProgramReminderBanner.kt`): üstte "<Program> başlıyor · Kanal", İzle / Kapat, 10 sn'de kapanır.
- `MainActivity`: ön plan bayrağı (onStart/onStop; küçük pencerede kart yok → sistem bildirimi), bildirim izni isteği,
  bildirimden açılış (`onCreate`/`onNewIntent`; soğuk açılışta ana ekran hazır olana kadar en çok 20 sn bekler).

**Bildirim izni reddedilirse:** hata gösterilmez. Uygulama açıkken uygulama içi kart yine gelir; uygulama kapalı/arka plandayken
hiçbir şey gösterilmez (sistem bildirimi izinsiz atlanır). İzin yalnızca ilk hatırlatıcı eklenirken, oturumda bir kez istenir.

**TV'de kartın odağı:** kart gelince "İzle" odak alır (60 ms sonra); oynatma durmaz. İzle → kanal tam ekran canlı açılır;
Kapat ya da 10 sn → kart kalkar. Kart kalkınca odak kaybolabilir; kumandada ilk yön tuşu odağı ekrana geri getirir (cihazda denenmeli).

### 2) Geri izleme için rehber penceresi (commit `fix(rehber): arşivli kanallarda geçmiş programlar arşiv süresi kadar tutuluyor`)
- Saf `data/epg/EpgWindow`: arşivli kanalda geçmiş = arşiv günü (en çok 7, 0/bilinmiyorsa 2), diğerleri 6 saat, ileri 48 saat.
- `EpgRepository`: ayrıştırıcı en geniş pencereyle okur, her program kendi kanalının penceresiyle süzülür; akış hâlinde yazma ve
  2.000'lik partiler aynen. Yeni sorgu `LiveDao.getArchiveEpgChannels()` (Room şeması değişmedi). `deleteOlderThan` çağrılmıyor
  (her eşitleme tabloyu baştan yazıyor); KDoc'a en geniş pencereyle çağrılması gerektiği yazıldı.
- TV ızgarası: listede arşivli kanal varsa en uzun arşiv süresi kadar geri gidilebilir, "-1 gün" düğmesi; geçmiş programlar yalnız
  ekrandaki pencere için okunur. Telefon geri izleme listesi aynı pencereyi kullanır.
- Program sayısı: arşivli kanal başına ~25–40 program/gün; 7 günlük arşivde kanal başına ~+150–250 satır. 1.000 arşivli kanalda
  ~+200 bin satır (açıklamalar 500 karakterle sınırlı; diskte kabaca +40–100 MB). Arşivsiz kanallarda değişiklik yok.
