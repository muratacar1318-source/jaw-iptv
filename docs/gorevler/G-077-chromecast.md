# G-077 — Chromecast ile TV'ye yansıtma

v2.0.0, Faz 4 (docs/v2-PLANI.md). Tek agent. Profiller (G-075/076) ile aynı dosyalara dokunmaz; oynatıcıya dokunur.

## Amaç
Telefon/tabletten izlenen canlı kanalı ya da filmi/bölümü tek dokunuşla Chromecast'e (veya Google TV'ye) göndermek.

## Yapılacaklar
1. Bağımlılıklar (`gradle/libs.versions.toml` + `app/build.gradle.kts`): `com.google.android.gms:play-services-cast-framework`
   (güncel kararlı sürüm) ve `androidx.mediarouter:mediarouter`. Ek bağımlılık ekleme.
2. `cast/CastOptionsProvider.kt` (`OptionsProvider`): varsayılan alıcı `CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID`;
   manifestte `com.google.android.gms.cast.framework.OPTIONS_PROVIDER_CLASS_NAME` meta-data.
3. `cast/CastController.kt`: `CastContext` güvenli edinme — Google Play Hizmetleri yoksa ya da `CastContext.getSharedInstance`
   hata verirse `null` döner, uygulama ÇÖKMEZ (try/catch + Log.w). Oturum durumu akışı (`isCasting: StateFlow<Boolean>`,
   cihaz adı), `castLive(channelName, logoUrl, url)`, `castVod(title, posterUrl, url, startMs)`, `play/pause/stop`.
   - Canlı: `XtreamRepository.buildLiveStreamUrl(streamId, useHls = true)` (m3u8), içerik türü `application/x-mpegURL`,
     `STREAM_TYPE_LIVE`.
   - Film/bölüm: uzantı mp4 ise `video/mp4`; m3u8 ise HLS; **mkv/avi/ts ise gönderme**, `UserMessages.show("Bu video biçimi TV'ye gönderilemiyor.")`.
   - Yayın sırasında telefondaki oynatıcı durdurulur (`playerManager.pause()`/`stop`): sağlayıcının tek bağlantı kuralı.
4. Oynatıcı üst çubuğuna (yalnız telefon/tablet, `!isTvDevice`, CastContext varsa) Material `MediaRouteButton`
   (`androidx.mediarouter.app.MediaRouteButton`, AndroidView ile; ikonu beyaz). 48dp dokunma alanı.
5. Yansıtma sürerken oynatıcı yerine sade bir "TV'de oynatılıyor — <cihaz adı>" paneli: oynat/duraklat, (canlıda)
   yukarı/aşağı kanal düğmeleri (mevcut `zapNextChannel/zapPreviousChannel` + yeni kanalı yeniden `castLive`), "Yansıtmayı durdur".
   Yansıtma bitince telefondaki oynatma kaldığı yerden sürmez; kullanıcı oynat'a basar.
6. Bütün metinler sade Türkçe; teknik hata metni kullanıcıya gösterilmez (Log.w). TV cihazında (`LocalIsTvDevice`) hiçbir
   Cast arayüzü görünmez.

## Kabul ölçütü
- Play Hizmetleri olmayan cihazda/emülatörde uygulama açılır, düğme görünmez, çökme yok.
- `./gradlew compileDebugKotlin testDebugUnitTest` geçer.
- Saf yardımcı için birim testi: uzantıdan içerik türü/gönderilebilirlik (`mp4`→ video/mp4, `m3u8`→ HLS, `mkv`/`ts` → gönderilmez).
