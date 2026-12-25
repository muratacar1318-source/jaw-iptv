# JAW IPTV 2.6.0 — geliştirme planı (25 Aralık 2026)

**Hedef:** 2.5.4'ten sonra biriken hız ve hata düzeltmelerini, yeni bir hata avından geçirip tek sürümde yayınlamak.
**Temel:** `perf/final-hiz-ve-hatalar` dalı (112 numaralı birleştirme isteği).

## 1. Bu sürüme girenler

| İş | Kabul ölçütü |
|---|---|
| Hız: açılış, kanal açılışı, günlük güncelleme, daha küçük paket | Yayın derlemesi başarılı; paket 2.5.4'ten küçük |
| Oynatma: yedek adres, yazılım çözücü, ses ve altyazı seçiminin taşınması | Birim testleri geçer; inceleme temiz |
| TV: duraklatma, sarma, Geri ve odak; 5 haneli kanal numarası | İnceleme temiz |
| Veri: abonelik durumu, bozuk rehber, küçülen paket, hesap adresiyle ekleme | Birim testleri geçer; inceleme temiz |
| Hata avı: oynatıcı, veri ve arayüz için üç ayrı inceleme | Doğrulanan her ağır hata düzeltilir (bölüm 3) |

## 2. Sürüm kapısı

1. Bütün birim testleri geçer, kod denetleyicisinde yeni hata yok.
2. Düzeltmeler ayrıca incelenir.
3. Yayın paketi bu bilgisayarda derlenir; imza parmak izi beklenenle aynıdır.
4. Yayındaki paketin özeti yereldekiyle aynıdır.

## 3. Hata avında bulunanlar

Dokuz hata bulundu, dokuzu da kodda doğrulandı ve düzeltildi. Hepsi kod okumasına dayanıyor; cihazda denenmedi.

| Alan | Hata | Kaynak |
|---|---|---|
| Veri | Sunucunun kaldırdığı +18 kategorinin içeriği güncelleme sırasında süzülmeden görünebiliyordu | eski |
| Veri | Canlı kategoriler geç yanıtlanınca bütün güncelleme duruyordu | bu dal |
| Oynatıcı | Yüklenirken "Oynat" görünen düğme yayını duraklatıyordu | bu dal |
| Oynatıcı | TV'de "Devam et" ile açılan filmde, yüklenirken basılan OK filmi duraklatıyordu | bu dal |
| Oynatıcı | "Tekrar dene", ilk adresi susan kanalda yedek adrese geçmiyordu | bu dal |
| Oynatıcı | Yedek adrese geçince kendiliğinden açılmış altyazı kaybolabiliyordu | bu dal |
| TV | Kanallar gelmeden tuşa basılınca rehber 1970 yılına takılıyordu | eski |
| TV | Açılır açılmaz Geri ya da Sol'a basınca Favoriler seçiliyordu | eski |
| Canlı TV | Kanallar okunurken "kanal yok" yazıyordu | eski |

## 4. Sonraki sürümlere kalanlar

- M3U listede canlı ve film kategorileri aynı kimliği paylaşıyor; düzeltmek kayıtlı gizleme ve sabitleme tercihlerini taşımayı gerektiriyor.
- Yeni gelen +18 kategorinin içeriği, kategori listesi okunana dek kısa süre görünebiliyor.
- Oynatıcı kitaplığının yükseltilmesi (G-065) ve Canlı TV'nin tek düzene inmesi (G-071): gerçek cihazda deneme ister.
- Kullanılmayan kodun temizlenmesi.
- Gerçek telefon, tablet, TV kutusu ve Chromecast denemesi.
