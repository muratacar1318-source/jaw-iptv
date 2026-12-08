# G-026 — Oynatma listeleri arayüzü: listelerim ekranı, ekle/düzenle/sil, hızlı geçiş

- **Öncelik:** 🟠
- **Agent dağılımı:** Tek agent
- **Branch:** `feat/oynatma-listesi-arayuz`
- **Commit mesajı:** `feat(playlist): listelerim ekranı, liste ekleme/düzenleme ve hızlı geçiş`
- **Ön koşul:** G-025 main'de olmalı. Değilse YAPMA, raporla.
- **Önce oku:** `docs/TASARIM-KURALLARI.md` (JawButton, JawSectionCard, JawChoiceChip…)

## Yapılacaklar

### 1) Ayarlar → yeni ilk kategori: **Listelerim**
(`SettingsSection` en üste: başlık "Listelerim", alt başlık "Oynatma listelerini ekle ve aralarında geç".)
- Her liste bir kart (`JawSectionCard`): **liste adı** (kalın), kullanıcı adı, "Son güncelleme: …", durum rozeti
  (Aktif / Süresi doldu… — G-012'deki `AccountInfoFormatter`), aktif listede "Şu an kullanılıyor" işareti.
- Kart işlemleri: **Geç** (aktif olmayanlarda, birincil), **Düzenle**, **Sil** (onaylı; "Bu listenin kanalları ve favorileri bu
  cihazdan silinir.").
- Altta **"+ Yeni liste ekle"** (birincil buton).

### 2) Liste ekle / düzenle formu (yan panel ya da tam ekran form; TV'de kumandayla doldurulabilir)
- **Liste adı** (zorunlu, ör. "Evdeki liste")
- **Sunucu:** iki seçenek (`JawChoiceChip`): **JAW sunucusu** (varsayılan — `AppConfig.DEFAULT_SERVER_URL` kullanılır,
  adres EKRANDA GÖSTERİLMEZ) / **Başka sunucu** (seçilirse "Sunucu adresi" alanı açılır; kullanıcı kendi girdiği adresi görür).
- **Kullanıcı adı**, **Şifre** (göster/gizle ikonlu).
- **Kaydet**: `addPlaylist`/`updatePlaylist` — doğrularken buton "Kontrol ediliyor…"; hata sade Türkçe metin.
- Düzenlemede kimlik/sunucu değiştiyse listenin içeriği yeniden indirilsin (G-025 akışı).

### 3) Hızlı geçiş
- **Telefon ana ekranı üst çubuğu:** uygulama adının yanına aktif liste adını gösteren küçük bir hap
  ("Ana liste ▾"). Tek liste varsa hap yine görünür ama dokununca doğrudan "Listelerim"e gider.
  Birden fazla liste varsa dokununca küçük bir seçim paneli (aktif olan işaretli) + altta "Listeleri yönet".
- **TV:** yan menüye "Listeler" öğesi (aynı seçim paneli).
- Geçiş sırasında tam ekran kısa yükleme katmanı: "Liste değiştiriliyor…". Hata olursa önceki listeye dönülür ve mesaj gösterilir.

### 4) Giriş ekranı ve Hesabım
- Giriş ekranı = ilk listeyi ekleme ekranı: başlık altına "İlk oynatma listeni ekle"; alanlar madde 2 ile aynı
  (Liste adı varsayılan "Ana liste").
- Ayarlar → **Hesabım**: başlığa aktif liste adını ekle ("Hesabım · Ana liste"); "Çıkış yap" butonu → **"Bu listeyi kaldır"**,
  onay metni: "Bu listenin kanalları ve favorileri bu cihazdan silinir. Diğer listelerin etkilenmez."

## Kurallar
Sunucu adresi (JAW sunucusu) hiçbir metinde görünmez; teknik terim yok; "sen" dili; TV'de her öğe kumandayla
erişilebilir; tasarım bileşenleri kullanılır.

## DOKUNMA
G-025 altyapısının mantığı (eksik görürsen raporla), oynatıcı, senkron, `AutoUpdateManager`, imza, CI, sürüm numarası.

## Test
- Yeni liste ekle (JAW sunucusu, başka kullanıcı) → doğrulanıyor → içerik indiriliyor → ana ekran yeni listeyle açılıyor.
- Üst çubuktaki hapla eski listeye geç → kanallar, favoriler, aramalar eski listeninki; "matrix" araması karışmıyor.
- Listeyi düzenle (ad değiştir) → kartta ve hapta yeni ad.
- Aktif olmayan listeyi sil → kart kalkıyor; aktif listeyi kaldır → diğer listeye geçiyor; son liste kaldırılırsa giriş ekranı.
- TV'de liste geçişi kumandayla yapılabiliyor.
- Yerelde sadece `./gradlew compileDebugKotlin`; APK üretme. Test edemediğini "test edilemedi" yaz.

---

## Agent raporu

- **Durum:** Tamamlandı, Claude'un incelemesine hazır.
- **Değişiklikler:**
  - `app/src/main/java/com/tivimax/player/ui/settings/SettingsPlaylistsSection.kt`: Ayarlar için yeni "Listelerim" kategorisi eklendi. Her liste `JawSectionCard` ile listeleniyor (liste adı, kullanıcı adı, son güncelleme zamanı `AccountInfoFormatter.formatLastSync` ile, "Şu an kullanılıyor" / "Hazır" / "İndirilmedi" rozetleri, Geç, Düzenle, Sil işlemleri). Silme işlemi için onay diyaloğu eklendi.
  - `app/src/main/java/com/tivimax/player/ui/settings/SettingsPlaylistsSection.kt` (`PlaylistFormDialog`): Liste ekleme ve düzenleme formu eklendi. Liste adı, JAW sunucusu / Başka sunucu seçimi (`JawChoiceChip`), kullanıcı adı, şifre alanları ve kontrol durumunda "Kontrol ediliyor…" gösterimi uygulandı.
  - `app/src/main/java/com/tivimax/player/ui/components/QuickPlaylistSwitchDialog.kt`: Telefon ve TV için ortak hızlı geçiş paneli oluşturuldu. Aktif liste rozetli, D-Pad odaklı, altta "Listeleri yönet" butonu barındırıyor.
  - `app/src/main/java/com/tivimax/player/ui/main/HomeScreen.kt`:
    - `HomeTopBar` üzerinde logo yanına aktif liste adı hapı ("Ana liste ▾") eklendi. Tek listede doğrudan "Listelerim" ayarlarına yönlendiriyor, birden fazla listede hızlı seçim panelini açıyor.
    - Liste geçişi sırasında tam ekran "Liste değiştiriliyor…" yükleme katmanı gösteriliyor.
  - `app/src/main/java/com/tivimax/player/ui/tv/TvNavigationRail.kt`: TV sol menüsüne "Listeler" öğesi eklendi ve hızlı geçiş diyaloğuna bağlandı.
  - `app/src/main/java/com/tivimax/player/ui/login/LoginScreen.kt`: İlk oynatma listesi ekleme ekranına uyarlandı; alt başlık "İlk oynatma listeni ekle" yapıldı, liste adı alanı (varsayılan "Ana liste"), JAW sunucusu / Başka sunucu seçimi (`JawChoiceChip`) eklendi, buton metni kontrol esnasında "Kontrol ediliyor…" olarak ayarlandı.
  - `app/src/main/java/com/tivimax/player/ui/settings/SettingsAccountSection.kt`: Başlık "Hesabım · $activePlaylistName" yapıldı, çıkış butonu "Bu listeyi kaldır" olarak güncellendi ve silme onay metni "Bu listenin kanalları ve favorileri bu cihazdan silinir. Diğer listelerin etkilenmez." olarak düzenlendi.
  - `app/src/main/java/com/tivimax/player/ui/settings/SettingsScreen.kt`: `SettingsSection.PLAYLISTS` ("Listelerim") ilk sıraya eklendi, yönlendirme ve alt sayfa yönetimi bağlandı.
  - `app/src/main/java/com/tivimax/player/ui/MainViewModel.kt`: `isSwitchingPlaylist` state flow, `openPlaylistsSettings`, `updatePlaylist` (kimlik değiştiğinde doğrulama ve senkron tetikleme, ad değişiminde yerel güncelleme), `login` içine opsiyonel liste adı desteği ve `switchPlaylist` hata durumunda önceki listeye geri dönüp kullanıcıya Türkçe Toast mesajı verme eklendi.
  - `app/src/test/java/com/tivimax/player/data/playlist/PlaylistArchitectureTest.kt`: Liste adı güncelleme ve kimlik değişikliğinde senkron sıfırlanma durumları için birim testleri eklendi.
- **Doğrulama:**
  - `./gradlew compileDebugKotlin` başarıyla derlendi (0 hata, 0 uyarı).
  - `./gradlew testDebugUnitTest` başarıyla tamamlandı (tüm testler geçti).
  - APK üretilmedi (`assembleRelease` çalıştırılmadı).
  - Fiziksel cihaz / TV etkileşimi yerel ortamda test edilemedi (emülatör/cihaz bağlı değil).

---

## 🔁 Düzeltme turu 1 (Claude incelemesi — 18 Ekim)

Genel yapı iyi; Listelerim, form, hızlı geçiş, TV "Listeler", geri dönüş güvenlik ağı doğru. Aşağıdaki 3 madde düzeltilmeden main'e alınmayacak. **Aynı dalda (`feat/oynatma-listesi-arayuz`) devam et**, önce `git pull`.

### 1. Hata mesajında sunucu adresi görünebiliyor (kural ihlali — zorunlu)
`XtreamRepository.authenticate` catch bloğu `"Bağlantı hatası: ${e.localizedMessage}"` döndürüyor. `localizedMessage` örneğin `Unable to resolve host "…"` gibi **sunucu adresini** içerir. Bu metin hem yeni `PlaylistFormDialog` (`errorMessage = err.message`) hem giriş ekranında kullanıcıya gösteriliyor.
- Kaynağında düzelt: catch bloğu kullanıcıya sabit Türkçe metin döndürsün, ayrıntıyı yalnızca `Log.w` ile logla. Öneri:
  - `UnknownHostException` / `ConnectException` / `SocketTimeoutException` / `IOException` → `"Sunucuya ulaşılamadı. İnternetini kontrol et."`
  - diğerleri → `"Bağlanılamadı. Bilgilerini kontrol edip tekrar dene."`
- `"Sunucu hatası: Kod ${resp.code}"` → `"Sunucu şu an yanıt vermiyor. Biraz sonra tekrar dene."` (kod sadece logda).
- Hiçbir kullanıcı metninde `e.message` / `e.localizedMessage` / URL / sunucu adı geçmesin.
- Saf bir `toUserMessage(Throwable)` yardımcısı yazıp birim testi ekle (host adı içeren bir exception verildiğinde dönen metinde host adı geçmediğini doğrula).

### 2. Ayarlar ilk açılışta doğrudan Listelerim alt sayfasına atlıyor
`MainViewModel.targetSettingsSection` başlangıç değeri `"PLAYLISTS"`. Bu yüzden telefonda Ayarlar'a ilk girişte menü yerine doğrudan Listelerim sayfası açılıyor (geri tuşu bekleneni yapmıyor).
- Başlangıç değeri `null` olsun. Yalnızca `openPlaylistsSettings()` çağrılınca `"PLAYLISTS"` olsun.

### 3. Düzenle formunda JAW adresi "Başka sunucu" alanına düşebilir
`PlaylistFormDialog` JAW listesini `playlist.serverUrl != AppConfig.DEFAULT_SERVER_URL` ile ayırıyor. Adres sonda `/` içerirse veya büyük/küçük harf farkı / eski https adresi varsa JAW listesi "Başka sunucu" sayılır ve **JAW adresi kutuda görünür**.
- Saf yardımcı ekle: `isJawServer(url)` → `url.trim().trimEnd('/')` değerini `SERVER_URL_HTTP` ve `SERVER_URL_HTTPS` ile `ignoreCase` karşılaştırır. Formda ve gereken her yerde bunu kullan. JAW listesinde adres kutusu her zaman boş kalsın.
- Birim testi ekle (sonda `/`, büyük harf, https varyantları).

### Dokunma
Güncelleme sistemi (AutoUpdateManager), imza/sürüm numarası, oynatıcı, senkron mantığı. APK üretme. Main'e birleştirme.

### Bitince
`./gradlew compileDebugKotlin testDebugUnitTest` → commit → aynı dala push. Agent raporuna "Düzeltme turu 1" başlığıyla ne yaptığını ekle.

### Düzeltme turu 1 Raporu

- **Durum:** Düzeltmeler tamamlandı, Claude incelemesine hazır.
- **Yapılanlar:**
  1. **Hata mesajlarında sunucu adresi gizlendi:**
     - `XtreamRepository.kt` içerisine saf `toUserMessage(Throwable)` yardımcısı eklendi. `UnknownHostException`, `ConnectException`, `SocketTimeoutException`, `IOException` ve türevleri için `"Sunucuya ulaşılamadı. İnternetini kontrol et."`, diğer istisnalar için `"Bağlanılamadı. Bilgilerini kontrol edip tekrar dene."` döndürülmesi sağlandı.
     - `authenticate` catch bloğundaki `e.localizedMessage` kaldırıldı, `toUserMessage(e)` kullanıldı. `!resp.isSuccessful` durumundaki HTTP kodu kullanıcı metninden çıkarılıp loga alındı, kullanıcıya `"Sunucu şu an yanıt vermiyor. Biraz sonra tekrar dene."` metni sunuldu.
     - `toUserMessage` için istisna mesajında host/ip adı bulunsa dahi kullanıcıya gösterilen metinde sunucu adresinin geçmediğini doğrulayan birim testi eklendi.
  2. **Ayarlar varsayılan alt sayfa sıfırlandı:**
     - `MainViewModel.targetSettingsSection` başlangıç değeri `null` yapıldı. Ayarlar ilk açıldığında doğrudan "Listelerim" alt sayfasına atlama sorunu giderildi.
  3. **JAW sunucu adresi kontrolü esnekleştirildi:**
     - `AppConfig.kt` dosyasına `isJawServer(url: String?): Boolean` yardımcısı eklendi. URL `trim()` ve `trimEnd('/')` temizliği yapılarak `SERVER_URL_HTTP` ve `SERVER_URL_HTTPS` ile `ignoreCase` karşılaştırılıyor.
     - `SettingsPlaylistsSection.kt` (`PlaylistFormDialog`) içerisinde `playlist.serverUrl != AppConfig.DEFAULT_SERVER_URL` kontrolü `!AppConfig.isJawServer(playlist.serverUrl)` ile değiştirildi. JAW sunucusu adresleri sonda `/`, büyük harf veya HTTPS olsa dahi "Başka sunucu" kutusuna düşmüyor ve JAW adresi kutuda görünmüyor.
     - `isJawServer` için sonda `/`, büyük/küçük harf, https/http varyantları ve özel sunucu adreslerini kapsayan birim testleri eklendi.
- **Doğrulama:**
  - `./gradlew compileDebugKotlin` başarıyla derlendi (0 hata, 0 uyarı).
  - `./gradlew testDebugUnitTest` çalıştırıldı, tüm testler (56 passed) başarıyla geçti.

