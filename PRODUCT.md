# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
IPTV aboneleri. Kullanıcı yalnızca kullanıcı adı ve şifresini girerek giriş yapar; uygulama gömülü sunucuya bağlanır.
İsteyen kullanıcı başka bir sunucu adresi girerek kendi aboneliğini de kullanabilir. Kullanıcılar Türkçe konuşur.

## Product Purpose
Canlı TV, film ve dizileri telefon, tablet ve Android TV'de hızlı, takılmadan izletmek. Başarı: kanal hızlı açılır,
kanal değiştirmek akıcıdır, yayın donduğunda kendi kendine toparlanır, kullanıcı aradığını az adımda bulur.

## Positioning
Gömülü sunucu sayesinde giriş için yalnızca kullanıcı adı ve şifre yeter; aynı uygulama hem dokunmatik ekranda hem
TV kumandasıyla tam çalışır. Kalan konumlandırma henüz belirlenmedi.

## Operating Context
- Telefon/tablet (dokunmatik, dikey ve yatay) ve Android TV / TV kutusu (kumanda, D-Pad odak) eşit önemde.
- Karanlık odada, kanepede ya da yatakta, uzun süreli izleme.
- Xtream Codes API; canlı yayın, EPG, film/dizi kataloğu, birden çok oynatma listesi.

## Capabilities and Constraints
- Kotlin + Jetpack Compose + Media3 ExoPlayer. Paket kimliği `com.tivimax.player` değişmez.
- Canlı TV (kanal listesi, kategori, EPG ızgarası), film ve dizi kataloğu, kaldığın yerden devam, favoriler,
  arama, ebeveyn kilidi, PiP, çift ekran, oynatıcı içi hızlı kanal değiştirme.
- TV yolu (`LocalIsTvDevice`) her arayüz değişikliğinde ayrıca kontrol edilir.
- Görsel kurallar `docs/TASARIM-KURALLARI.md` ve `ui/design/JawDesign.kt` tokenlarında; sabit `Color(0x…)` yazılmaz.

## Brand Commitments
- Ad: JAW IPTV (eski adı Vega IPTV; eski ad hiçbir yerde görünmez).
- Logo henüz yok.
- Kullanıcıya görünen metinlerde "GitHub", URL veya sunucu adresi geçmez; hata mesajları sade Türkçedir.

## Evidence on Hand
Kullanıcı yorumu, ölçüm, basın ya da referans müşteri yok; uydurulmaz.

## Product Principles
1. Yayın her şeyden önce gelir: arayüz izlemenin önüne geçmez.
2. Dokunmatik ve kumanda eşit vatandaştır; biri için yapılan diğerini bozmaz.
3. Az adım: kanal, film ya da bölüm en kısa yoldan açılır.
4. Sorun anında sade Türkçe ve toparlanma; teknik ayrıntı kullanıcıya gösterilmez.

## Accessibility & Inclusion
TV'de 3 metre okuma mesafesi ve görünür odak; telefonda dokunma hedefleri ve karanlık ortamda okunabilir kontrast.
