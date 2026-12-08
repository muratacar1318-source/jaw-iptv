# JAW IPTV — v2.0.0 planı

**Hedef:** Kullanıcının ilk dokunuşta anladığı, kolay ve güvenilir bir oynatıcı. Öncelik sırası:
1. **Kullanıcı dostu arayüz ve kolaylık** (en önemli),
2. **Stabilite ve hız**,
3. **Yeni özellikler** (profiller, ekrana yansıtma).

Kural: v2'de **hiçbir mevcut özellik kaldırılmaz** (Raflar/Liste görünümü, çift ekran, PiP, ebeveyn kilidi,
kategori yönetimi, birden çok liste vb.). Sadeleştirme, özellikleri saklamak değil, bulmayı kolaylaştırmaktır.

Kapsam dışı (kullanıcı kararı, 9 Aralık): iOS sürümü şimdilik yok. Ortak Kotlin kodu (Compose Multiplatform) ileride
istenirse Faz 1'deki bölme işleri buna zemin hazırlar.

---

## Durum (9 Aralık gecesi, Claude — kullanıcı "soru sorma, bitir" dedi)

| Görev | Durum | Commit |
|---|---|---|
| Plan | ✅ | acfefc8 |
| G-068 Tasarım yönü "Grafit" + DESIGN.md (yön kullanıcıya sorulmadan seçildi; değiştirmek yalnız palet) | ✅ cihazda bakılmadı | 515ee9b |
| G-069 Logo (J + kırmızı nokta), uygulama simgesi, TV afişi | ✅ cihazda bakılmadı | 515ee9b |
| G-075/G-076 Profiller | ✅ derleme + 9 birim testi; cihazda denenmedi | 8a39eb0 |
| G-077 Chromecast | ✅ derleme + 4 birim testi; gerçek Chromecast ile denenmedi | dc0e90c |
| G-066 Liste performansı | ✅ anahtarlar zaten vardı; ana sayfa listelerine çökme koruması | 537e48d |
| G-073 Boş durumlar | ✅ (ağ hatası ekranı gerekmedi: listeler yerel veritabanından) | 537e48d |
| Önceden: geri tuşu Android 13+, 48dp, Snackbar, kanal düğmeleri | ✅ | 67d0cb9, 171099c, 85a3a2f |
| G-054, G-055, G-058, G-065, G-067 (Faz 1) | ⏳ bilerek yapılmadı: büyük bölme/yükseltme işleri cihazda test edilmeden riskli | — |
| G-070, G-071, G-072, G-074 (Faz 2 kalanı) | ⏳ | — |
| Faz 5, Faz 6 | ⏳ | — |
| K-1 Release imza anahtarı | ❗ kullanıcıda: bu bilgisayarda yok | — |

---

## Faz 0 — Ön koşullar (kullanıcı)

| # | İş | Neden |
|---|---|---|
| K-1 | **Release imza anahtarını bul** (`2E:5C:18:FE:…` parmak izli eski `debug.keystore`) ve `C:\Users\murat\.android\` altına koy; bir kopyasını güvenli yere yedekle | Bu anahtar olmadan v2, kurulu telefonlara **güncelleme olarak kurulamaz**. Bulunamazsa: herkes uygulamayı bir kez kaldırıp yeniden kurmak zorunda kalır (veriler gider) — o durumda v2.0.0 bu geçişi yapacak sürüm olur ve yeni, yedekli bir release anahtarı oluşturulur. |
| K-2 | Faz 2'deki tasarım yönü seçimi (3 seçenekten biri) | Logo ve renk dili kullanıcının zevkine bağlı. |

---

## Faz 1 — Stabilite ve hız (temel; sonraki fazlar bu dosyalara dokunduğu için önce)

| # | Görev | Kabul ölçütü |
|---|---|---|
| G-054 | MainViewModel'i cephe yöntemiyle böl (davranış değişmeden) — yazılı görev | Birim testleri geçer; dosya < 1500 satır; liste değiştirme, senkronizasyon, oynatma aynen çalışır. |
| G-055 | PlayerScreen'i dosyalara böl — yazılı görev | Davranış aynı; geri tuşu sırası (kilit → paneller → sayı tuşlama → denetimler → çift ekran → çık) korunur. |
| G-058 | Film/dizide takılma bekçisi (canlıdaki G-044'ün karşılığı) — yazılı görev | Bağlantı sessizce koparsa 60 sn yerine ≤ 10 sn içinde kalınan saniyeden devam. |
| G-065 | Media3 + FFmpeg eklentisi yükseltmesi — yazılı görev | TS, HLS, MKV (AC3/EAC3 ses) telefon ve TV'de açılır; 30 dk canlı izlemede donma yok. |
| G-066 | **Liste performansı:** 125 Lazy listede `key`/`contentType`; kanal ve afiş kartlarında gereksiz yeniden çizimi kaldır | 5.000 kanallı listede hızlı kaydırmada kare düşmesi yok (Android Studio profil kaydı ile ölçülür). |
| G-067 | **Açılış hızı:** Baseline Profile + açılışta yapılan işlerin ertelenmesi | Soğuk açılış ilk kareye kadar ölçülür; hedef mevcut süreden en az %30 kısa. |

Agent dağılımı: G-054 → G-055 sırayla (aynı dosyalar); G-058 G-055'ten sonra; G-066 ve G-067 ayrı dosyalarda, paralel olabilir.

---

## Faz 2 — Yeni görünüm ve kolaylık (v2'nin yüzü)

Yöntem: Impeccable (`shape` → yön seçimi → `DESIGN.md` → ekran ekran uygulama → `polish`). Her ekran telefon **ve** TV için
kontrol edilir; yazı ölçeği 1.3'te taşma olmamalı.

| # | Görev | Kabul ölçütü |
|---|---|---|
| G-068 | **Tasarım yönü:** 3 farklı görsel yön (renk, yazı, yüzey dili) ekran görüntüsüyle sunulur; kullanıcı birini seçer; `DESIGN.md` yazılır | Kullanıcı onayı; elektrik mavisi + lacivert hazır tema bırakılır. |
| G-069 | **Logo, uygulama simgesi, TV afişi (320×180)** seçilen yöne göre | Android hazır simgesi kalkar; TV başlatıcısında özel afiş görünür. |
| G-070 | **Tasarım sistemi:** renkler Material rollerine, tek yazı ölçeği (TV'de büyür), 48dp dokunma, odak çerçevesi; elle yazılmış 239 renk ve 81 yazı boyutu token'a bağlanır | Kodda sabit `Color.White/Black` ve elle `fontSize` kalmaz (video üstü karartmalar hariç). |
| G-071 | **Canlı TV tek düzen sistemi:** bugünkü 4–5 ayrı düzen (LiveTvScreen, WideScreen, modern, shelf, TvLiveScreen) tek bileşen setine iner; **Raflar** ve **Liste** görünümleri seçenek olarak kalır | Telefon dikey/yatay, tablet ve TV aynı bileşenleri kullanır; ayarlardaki iki görünüm aynen çalışır. |
| G-072 | **Ana sayfa, film/dizi detayı ve oynatıcı** yeni dile geçer; gradyan/vitrin kalıpları sadeleşir | Her ekranda tek belirgin ana eylem ("İzle / Devam et"); başlık üstü etiket yok. |
| G-073 | **Kolaylık:** ilk açılış (giriş → cihaz türü → ilk liste, en fazla 3 adım), boş durumlar ("Favorin yok — kanalda ☆'a dokun"), hata durumları (sade Türkçe + "Tekrar dene"), aramaya her ekrandan tek dokunuşla erişim | Yeni kullanıcı ilk kanalı 60 sn içinde açar; hiçbir ekranda boş beyaz/siyah alan ya da teknik hata metni yok. |
| G-074 | **Ayarlar sadeleşmesi:** sık kullanılanlar üstte, gelişmişler "Gelişmiş" altında; hiçbir ayar kaldırılmaz | Her ayar en fazla 2 dokunuşta; arama kutusuyla ayar bulunur. |

Agent dağılımı: G-068 ve G-069 önce (kullanıcı onayı bekler); G-070 sonra; G-071, G-072, G-073, G-074 G-070'ten sonra
ve farklı ekranlarda olduğu için ikişer ikişer paralel.

---

## Faz 3 — Profiller

| # | Görev | Kabul ölçütü |
|---|---|---|
| G-075 | **Profil altyapısı:** favoriler, izleme ilerlemesi, son kanallar, arama geçmişi, +18 kilidi ve görünüm tercihleri profil başına; mevcut veriler "Ana profil"e aynen geçer (taşıma yok, mevcut anahtarlar varsayılan profil) | Güncellemeden sonra hiçbir favori/ilerleme kaybolmaz (birim testi); profil silinince yalnız o profilin verisi gider. |
| G-076 | **Profil ekranları:** profil seçici, ekle/düzenle/sil (ad + renkli baş harf), profil başına PIN; TV'de kumandayla tam kullanım | Tek profil varken seçici hiç görünmez; 2+ profilde açılışta seçici, son kullanılan önde. |

Varsayılan kararlar (aksi söylenmedikçe): en fazla 5 profil; profil resmi yerine renkli baş harf; "çocuk profili"
= +18 kategoriler tamamen gizli ve PIN'siz açılamaz.

---

## Faz 4 — Ekrana yansıtma

| # | Görev | Kabul ölçütü |
|---|---|---|
| G-077 | **Chromecast:** oynatıcıda yansıtma düğmesi (yalnız telefon/tablet); canlı yayın HLS olarak gönderilir; yansıtırken telefonda oynatma durur (tek bağlantı kuralı); telefonda mini denetim (oynat/duraklat, kanal yukarı/aşağı, durdur) | Canlı kanal ve MP4 film Chromecast'te açılır; desteklenmeyen biçimde (ör. MKV) sade Türkçe uyarı. |

Notlar: Google Play Hizmetleri olmayan cihazlarda düğme gizlenir. Chromecast'in kendi oynatıcısı MPEG-TS ve MKV'yi
açamaz; canlı için sunucunun HLS çıkışı kullanılır, açılmazsa kullanıcıya bildirilir. AirPlay iOS ile birlikte ertelendi.

---

## Faz 5 — Bekleyen özellikler (mevcut kuyruk, kaldırılmadı)

- G-060 Toplu program rehberi (2 gün) · G-061 Geri izleme · G-064 Program hatırlatıcı.
  Faz 2'deki yeni rehber tasarımıyla birlikte ele alınır; G-071'den sonra.

---

## Faz 6 — v2.0.0 sürümü

| # | Görev | Kabul ölçütü |
|---|---|---|
| G-078 | **Sürüm kontrol listesi:** telefon (Android 13–17), tablet, TV kutusu; geri hareketi, yazı ölçeği 1.3, karanlık oda okunurluğu, 2 saat kesintisiz canlı, liste değiştirme, profil geçişi, Chromecast | Listede her madde işaretli; çökme günlüğü boş. |
| G-079 | `versionName = "2.0.0"`, sürüm açıklaması (en fazla 6 madde, sade Türkçe) | AGENTS.md sürüm kuralları; imza SHA-256 kontrolü K-1'deki anahtarla. |

---

## Sıra özeti

Faz 0 (kullanıcı) → Faz 1 → Faz 2 (G-068/G-069 onayı) → Faz 3 ve Faz 4 (paralel, farklı dosyalar) → Faz 5 → Faz 6.
Görevler onaydan sonra `YAPILACAKLAR.md`'ye yazılır ve her biri için `docs/gorevler/` altında ayrıntılı tarif açılır.
