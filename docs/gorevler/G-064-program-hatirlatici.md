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
_(Agent doldurur.)_
