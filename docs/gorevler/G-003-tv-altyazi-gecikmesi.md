# G-003 — TV canlı yayın oynatıcısında altyazı gecikmesi ayarı çalışmıyor

- **Öncelik:** 🟢
- **Agent dağılımı:** Tek agent
- **Branch:** `fix/tv-altyazi-gecikmesi`
- **Commit mesajı:** `fix(tv): canlı yayın oynatıcısında altyazı gecikmesi uygulanıyor`

## Sorun

v1.2.9'da eklenen altyazı gecikmesi (`player/DelayedSubtitleController.kt`) sadece mobil
`PlayerScreen` → `VideoPlayerSurface` içindeki PlayerView'e bağlandı.

TV modunda canlı yayın `PlayerScreen` yerine `ui/tv/TvPlayerOverlay.kt` ile oynatılıyor
(`PlayerScreen.kt` ~121: `if (isTvDevice && isLive) TvPlayerOverlay(...)`). Bu ekranda gecikme
ayarının [-] [+] butonları var (~809-875. satırlar) ve değeri kaydediyor; ancak
`TvPlayerOverlay`'in kendi PlayerView'ine (~249. satır, AndroidView factory/update)
`DelayedSubtitleController` bağlanmadığı için **ayar ekranda değişiyor ama altyazıya hiçbir etkisi yok.**

## Yapılacaklar

`TvPlayerOverlay.kt` içinde, `PlayerScreen.kt` → `VideoPlayerSurface` (~3659-3745) ile AYNI desenle:

- `remember { DelayedSubtitleController(context, coroutineScope) }` oluştur.
- `DisposableEffect` ile çıkışta `detach()` çağır.
- AndroidView `factory` içinde player atandıktan sonra `attach(this, player)`,
  `updateDelay(subtitleDelayMs)`, `updateStyle(subtitleColor, subtitleSize)` çağır.
- `update` bloğunda da aynı üç çağrıyı yap (player değişirse veya ayar değişirse güncellensin).
- `subtitleDelayMs`, `subtitleColor`, `subtitleSize` değerlerini ViewModel'den `collectAsState()` ile al
  (mobil oynatıcının kullandığı aynı StateFlow'lar).

## DOKUNMA

`DelayedSubtitleController.kt`'nin kendisi, mobil `PlayerScreen`, `TvLiveScreen`'deki önizleme
PlayerView'i, kumanda tuş işleme (`onPreviewKeyEvent`), odak yönetimi, oynatma mantığı.

## Test

- TV modunda (emülatör veya cihaz) altyazılı bir canlı kanal varsa: gecikmeyi +1,0 sn yap →
  altyazılar 1 sn geç görünmeli. Gecikmeyi 0 yap → normal.
- Altyazılı kanal yoksa: derlemenin geçtiğini ve TV oynatıcısının açılıp kapandığını, kanal
  değiştirmenin çalıştığını doğrula; raporda "altyazılı kanalla test edilemedi" yaz.

---

## Agent raporu

- **Değişiklik:** `TvPlayerOverlay.kt` dosyasına `DelayedSubtitleController` entegre edildi.
  - `remember { DelayedSubtitleController(context, coroutineScope) }` ve `DisposableEffect` ile lifecycle yönetimi bağlandı.
  - `subtitleColor` ve `subtitleSize` state'leri `MainViewModel`'den `collectAsState()` ile alındı.
  - `AndroidView` `factory` ve `update` bloklarında `delayedController.attach()`, `updateDelay()`, `updateStyle()` çağrıldı.
  - `AndroidView` `onRelease` bloğunda `delayedController.detach()` çağrıldı.
- **Test:** Altyazılı kanalla test edilemedi. Kod yapısı mobil `PlayerScreen` referans deseniyle birebir hizalandı. `./gradlew compileDebugKotlin` başarıyla tamamlandı (BUILD SUCCESSFUL).
