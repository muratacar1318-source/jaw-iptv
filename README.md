# JAW IPTV

[![Android Build](https://github.com/muratacar1318-source/jaw-iptv/actions/workflows/android-build.yml/badge.svg)](https://github.com/muratacar1318-source/jaw-iptv/actions/workflows/android-build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

> **English:** JAW IPTV is an open-source IPTV player for Android phones, tablets and Android TV, written in
> Kotlin with Jetpack Compose and Media3 (ExoPlayer). It talks to the Xtream Codes player API and supports
> live TV with an EPG grid, movies and series, resume playback, favorites, search, parental lock,
> picture-in-picture and in-player fast channel switching. The same app works fully with touch gestures and
> with a TV remote (D-pad focus). A white-label config (`AppConfig.kt`) lets a provider ship its own branded
> build. Signed APKs are published on the [Releases](https://github.com/muratacar1318-source/jaw-iptv/releases)
> page. The app is a player only: it ships no channels or content. The UI and docs are currently in Turkish;
> English localization is on the roadmap. Licensed under MIT.

Telefon, tablet ve Android TV için IPTV oynatıcı. Kullanıcı yalnızca kullanıcı adı ve şifresiyle giriş yapar;
sunucu adresi uygulamaya gömülüdür, istenirse başka bir sunucu girilebilir.

---

## Özellikler

- **Dokunmatik ve kumanda:** Telefonda hareketlerle, TV'de kumandayla tam kullanım.
- **Oynatıcı hareketleri:** Sol tarafta dikey kaydırma parlaklık, sağ tarafta ses; çift dokunuşla 10 sn ileri/geri.
- **Hızlı kanal değiştirme:** Yayın durmadan yandan açılan kanal listesi.
- **Film ve dizi:** Puan, afiş, konu özeti, oyuncular, sezon ve bölüm seçici.
- **Kaldığın yerden devam:** Film ve bölümlerde izleme konumu otomatik kaydedilir.
- **Bağlantı testi:** Yayın donduğunda sunucu bağlantısını ölçen dahili test.
- **Dokunma kilidi ve resim içinde resim:** Yanlışlıkla dokunmayı engelleyen kilit; başka uygulamadayken kayan pencerede izleme.

---

## 🛠 Mimari ve Teknoloji Yığını

- **Dil & Arayüz:** %100 Modern Kotlin + Jetpack Compose + Material 3 (OLED Midnight Dark Theme)
- **Video Oynatma Motoru:** AndroidX Media3 (ExoPlayer)
  - Donanım hızlandırmalı video çözümleme (Hardware Acceleration)
  - HLS (`.m3u8`), TS (`.ts`), DASH (`.mpd`) ve Progressive MP4/MKV desteği
  - Hızlı kanal geçişi (fast zapping) için optimize edilmiş 800ms başlatma tamponu (`DefaultLoadControl`)
- **Ağ & API:** OkHttp 4 + Gson + Xtream Codes Player API (`player_api.php`)
- **Görsel Önbellekleme:** Coil Compose (kanal logoları ve film afişleri için yüksek performanslı önbellek)
- **Veri Depolama:** Jetpack DataStore Preferences (şifreler, favoriler, izleme süreleri)

---

## ⚙️ Kendi IPTV Servisinizi Ayarlama (White-Label)

Uygulamanın varsayılan sunucu adresini, marka ismini ve iletişim bilgilerini değiştirmek için:

Dosya: `app/src/main/java/com/tivimax/player/data/config/AppConfig.kt`

```kotlin
object AppConfig {
    const val APP_NAME = "Kendi Markanız"
    const val APP_TAGLINE = "Hızlı ve Kesintisiz IPTV Deneyimi"

    // Kendi IPTV Sunucunuzun Adresi ve Portu:
    const val DEFAULT_SERVER_URL = "http://kendi-iptv-sunucunuz.com:8080"

    // Yedek Sunucu Domainleri (ISP engellerine karşı otomatik denenir):
    val FALLBACK_DOMAINS = listOf(
        "http://yedek1.kendi-iptv-sunucunuz.com:8080",
        "http://yedek2.kendi-iptv-sunucunuz.com:8080"
    )

    // Destek Hatları (Ayarlar menüsünde görünür):
    const val SUPPORT_WHATSAPP = "+905xxxxxxxxx"
    const val SUPPORT_TELEGRAM = "t.me/kullaniciadiniz"
}
```

Bu ayarı yaptıktan sonra müşterileriniz sunucu adresi girmekle uğraşmaz; yalnızca **Kullanıcı Adı** ve **Şifre** yazarak tek tıkla bağlanırlar.

---

## 📱 Dokunmatik Oynatıcı Kontrolleri Rehberi

- **Sol Tarafta Yukarı/Aşağı Kaydırma:** Ekran parlaklığını anlık olarak ayarlar (%0 - %100).
- **Sağ Tarafta Yukarı/Aşağı Kaydırma:** Medya ses seviyesini ayarlar (%0 - %100).
- **Sol Tarafa Çift Tıklama:** 10 saniye geri sarar.
- **Sağ Tarafa Çift Tıklama:** 10 saniye ileri sarar.
- **Ekran Ortasına Çift Tıklama:** En-boy oranını döngüsel olarak değiştirir:
  - `FIT`: Orijinal yayın oranını korur.
  - `FILL`: Ekrandaki siyah boşlukları dolduracak şekilde kırpar.
  - `ZOOM`: Hafif yakınlaştırma uygular.
  - `16:9`: Standart geniş ekran moduna sabitler.
- **Hızlı Kanal Çekmecesi:** Canlı yayın sırasında sol üstteki liste simgesine tıklandığında yayın kesilmeden yarı saydam kanal listesi açılır. Buradan başka bir kanala tıklandığında yayın hemen o kanala geçer.
- **Kilit Simgesi:** Tüm dokunmatik hareketleri kilitler; istenmeyen dokunmaları engeller.
- **PiP Simgesi:** Uygulamayı arka plana atıp kayan pencerede yayını sürdürür.

---

## 📦 APK Derleme ve Dağıtım

### Debug APK (Test için):
```bash
./gradlew assembleDebug
```
Üretilen APK: `app/build/outputs/apk/debug/app-debug.apk`

### İmzalı Release APK (Müşterilere dağıtım için):
```bash
./gradlew assembleRelease
```
Üretilen APK: `app/build/outputs/apk/release/app-release-unsigned.apk`

---

## 📄 Lisans

MIT. Ayrıntılar için [LICENSE](LICENSE) dosyasına bakın. Uygulama yalnızca bir oynatıcıdır; içinde kanal ya da
içerik yoktur, kullanıcı kendi aboneliğinin bilgileriyle giriş yapar.
