# G-082 — M3U oynatma listesi desteği

- **Öncelik:** 🟢 (büyük özellik)
- **Agent dağılımı:** Tek agent. **Ön koşul:** G-060 (XMLTV ayrıştırıcı `data/epg/XmltvParser.kt`, `EpgRepository`) branch'i/main'de.
- **Branch:** `feat/m3u-liste` (G-060 main'de değilse `feat/toplu-program-rehberi`'nden aç, PR tabanı main)
- **Commit mesajları:** `feat(m3u): ...` (bölüm başına commit)
- **Dokunulabilecek dosyalar** (`app/src/main/java/com/tivimax/player/` altına göre):
  - `data/playlist/Playlist.kt`, `data/playlist/PlaylistRepository.kt`
  - yeni `data/m3u/M3uParser.kt`, `data/m3u/M3uSync.kt`
  - `data/repository/XtreamRepository.kt` (yalnız liste türüne göre dallanma: M3U ise Xtream API çağrısı yapılmaz, akış adresi `directSource`)
  - `data/epg/EpgRepository.kt` (yalnız harici XMLTV adresinden indirme girişi)
  - `ui/MainViewModel.kt` / `ui/vm/*` (yalnız eşitleme adımlarının M3U yolu), `ui/sync/PlaylistSyncScreen.kt` (adım metinleri)
  - Liste ekleme/düzenleme arayüzü: `ui/login/LoginScreen.kt`, `ui/settings/SettingsPlaylistsSection.kt`
  - Hesap ekranı: M3U listede Xtream'e özel hesap bilgileri gizlenir (`ui/settings/SettingsAccountSection.kt`)
  - yeni testler `app/src/test/java/com/tivimax/player/data/m3u/*`
  - Rapor: bu dosyanın en altı. `YAPILACAKLAR.md`'ye DOKUNMA.

## Kararlar (Claude verdi)
1. **Model:** `Playlist`'e `type: String = "xtream"` (`"m3u"`), `m3uUrl: String = ""`, `epgUrl: String = ""` (JSON alanları, eski kayıtlar
   varsayılanla okunur — G-048 deseni, `@SerializedName` sabit). M3U'da `serverUrl/username/password` boş.
2. **Ekleme:** Liste ekleme ekranında üstte seçim: "Kullanıcı adı ve şifre" (mevcut) / "Liste adresi (M3U)". M3U'da alanlar:
   liste adı, liste adresi, isteğe bağlı "Program rehberi adresi". Doğrulama: adres indirilebiliyor ve `#EXTM3U` ile başlıyor.
3. **Ayrıştırma (`M3uParser`, saf, akış hâlinde):** `#EXTINF:-1 tvg-id="" tvg-name="" tvg-logo="" group-title="",Ad` + sonraki satır
   adres. `#EXTM3U url-tvg="..."`/`x-tvg-url` varsa ve kullanıcı rehber adresi girmediyse o kullanılır. Bozuk satır atlanır.
   Dosya önce diske indirilir (G-028 indirme yardımcısı yeniden kullanılır), belleğe tamamen alınmaz.
4. **Veritabanı:** Şema değişmez. Kanallar `live_streams`'e: `streamId` = adresin kararlı pozitif özeti (çakışmada +1 ile kaydır),
   `num` = sıra, `name`, `streamIcon` = tvg-logo, `epgChannelId` = tvg-id (yoksa tvg-name), `categoryId` = group-title'ın kararlı
   özeti, `directSource` = adres. Kategoriler `live_categories`'e group-title adlarıyla (boşsa "Diğer").
5. **Film:** Adresi `.mp4/.mkv/.avi/.mov/.m4v` ile biten ya da yolunda `/movie/` geçen kayıtlar `vod_streams`'e (kategori = group-title,
   `containerExtension` uzantıdan, oynatma adresi `directSource`). Dizi sınıflandırması YAPILMAZ (dizi sekmesi M3U'da boş, "Bu listede dizi yok").
6. **Oynatma:** M3U listede canlı/film adresi doğrudan `directSource`; Xtream adres üretimi (`buildLiveStreamUrls`, `buildVodStreamUrls`)
   bu durumda `listOf(directSource)` döner. Geri izleme M3U'da yok (catchup etiketleri bu görevde desteklenmez).
7. **Rehber:** `epgUrl` doluysa G-060'ın indirme+ayrıştırma yolu bu adresle çalışır (`xmltv.php` yerine). Boşsa rehber yok, sessiz.
8. **Eşitleme adımları:** M3U'da "Liste indiriliyor → Kanallar → Filmler → Program rehberi"; Xtream adımları aynen kalır.
9. **Güvenlik/metin:** Liste adresi arayüzde ve log'da gösterilmez (yalnız liste adı). Hata metinleri genel Türkçe
   ("Liste açılamadı. Adresi kontrol et."), ayrıntı `Log.w` ile yalnız sınıf adı.

## Test
- `M3uParserTest`: öznitelikli/özniteliksiz EXTINF, tırnaksız değer, BOM, CRLF, `url-tvg`, boş group-title, film uzantısı ayrımı,
  bozuk satır atlama, kararlı kimlik (aynı adres aynı kimlik).

## 🚫 DOKUNMA
Xtream yolunun davranışı (Xtream listeler aynen çalışmalı), Room şeması, oynatıcı dosyaları (`player/`), `AutoUpdateManager`,
imza ayarları, `.github/workflows/`, sürüm numarası. Release yapma.

## Kontrol
- `./gradlew :app:testDebugUnitTest` (BelowNormal öncelik, pencere açmadan; bitince `./gradlew --stop`) → geçmeli.
- Push et, PR aç (gövde Türkçe, sonunda Claude Code satırı). Raporda: örnek bir M3U ile (internetten herkese açık test listesi,
  ör. iptv-org) eşitlemeyi denedin mi; cihaz yoksa belirt.

## Agent raporu
_(Agent doldurur.)_
