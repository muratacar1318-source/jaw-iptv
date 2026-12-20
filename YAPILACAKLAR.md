# JAW IPTV — Yapılacaklar

Bu dosya projenin **tek iş listesidir**. Görevleri Claude yazar, kodlayıcı agent (Antigravity,
Android Studio agent vb.) uygular. Her görevin tam tarifi `docs/gorevler/` altındaki dosyadadır.

---

## 🤖 Agent için çalışma talimatı

Kullanıcı "yapılacakları kontrol et ve uygula" dediğinde:

1. `git checkout main && git pull` yap. `AGENTS.md` kurallarını oku ve uygula.
2. Aşağıdaki **Bekleyen görevler** tablosunda, durumu `⏳ Bekliyor` olan **en üstteki** görevi seç.
   Aynı anda yalnızca **bir** görev yap.
3. Görevin dosyasını (`docs/gorevler/...`) baştan sona oku. Dosyadaki branch adını, kapsamı,
   "DOKUNMA" listesini ve test adımlarını aynen uygula.
4. Bitince:
   - **Derleme yapma / APK üretme** (kullanıcı özellikle istemedikçe). Derleme kontrolünü GitHub otomatik yapar.
   - Görev branch'ine commit edip push et. **main'e merge ETME.**
   - Görev dosyasının en altındaki **Agent raporu** bölümünü doldur (ne yaptın, hangi dosyalar,
     test sonuçları, sorunlar). Bu rapor değişikliği görev branch'inde commit et.
   - Bu tablodaki durumu `🔍 İncelemede (branch: ...)` yap — bu değişikliği de görev branch'inde yap.
5. Kullanıcıya kısa bir özet ver ve DUR. Sıradaki göreve kullanıcı tekrar söylemeden geçme.

**Agent dağılımı:** Her görev dosyasının başında `Agent dağılımı` satırı vardır.
- `Tek agent` → görevi tek başına, tek branch'te yap.
- `N agent (paralel)` → görev dosyasındaki "Agent bölümleri" kısmında her agent için ayrı iş, ayrı branch ve
  dokunabileceği dosyalar yazılıdır. Kullanıcı her agent'a hangi bölümü yapacağını söyler
  (ör. "G-00X Bölüm A'yı yap"). Bir agent SADECE kendi bölümündeki dosyalara dokunur; başka bölümün dosyasını
  değiştirmesi gerekirse durur ve raporlar.

Görev dosyası belirsizse veya tarif edilenle kod uyuşmuyorsa: tahmin yürütme, raporda soruyu yaz ve dur.

**Durumlar:** ⏳ Bekliyor · 🔍 İncelemede (agent bitirdi, Claude kontrol ediyor) ·
✅ Tamamlandı (main'e alındı) · ⏸️ Ertelendi

---

## 📋 Bekleyen görevler

| # | Görev | Öncelik | Durum |
|---|---|---|---|
| G-060 | Toplu program rehberi arka planda indirilsin, rehber 2 gün ileri | 🟢 | ✅ Tamamlandı (v2.1.0, 20 Aralık) |
| G-061 | Geri izleme: rehberde geçmiş programa tıklayıp izleme — **G-060'tan sonra** | 🟢 | ✅ Tamamlandı (v2.1.0, 20 Aralık) |
| G-080 | TV ana ekranında "Devam et", sesli arama, elle izlendi işareti | 🟡 | ✅ Tamamlandı (v2.1.0, 20 Aralık) |
| G-081 | Kanal sıralama ve "Gruplarım" (özel kanal grupları) | 🟡 | ✅ Tamamlandı (v2.1.0, 20 Aralık) |
| G-064 | Program hatırlatıcı ("Başlayınca haber ver") — **G-060'tan sonra** | 🟢 | ✅ Tamamlandı (v2.1.0, 20 Aralık) |
| G-082 | M3U oynatma listesi desteği — **G-060'tan sonra** | 🟢 | ✅ Tamamlandı (v2.1.0, 20 Aralık) |
| G-035 | TV ana sayfa yeni düzen (büyük vitrin + yatay şeritler) | 🟡 | ⏸️ Kullanıcı onayı bekliyor — **agent başlamasın** |

---

## ✅ Tamamlananlar

| # | Görev | Main'e alındı |
|---|---|---|
| G-062 | Sarmadan sonra takılınca 5 sn'de, ilk deneme mesajsız yeniden bağlanma; tampon dışı sarmada eski bağlantılar kapatılıyor; Ayarlar → Hakkında → "Sorun bildir" son 80 oynatma olayını paylaşıyor — PR #76 (cihazda denenecek) | 13 Kasım |
| G-034 | Detaydan/oynatıcıdan dönünce aynı afiş ve kaydırma (sonsuz kaydırma sınırı dahil); TV'de odak aynı afişte — PR #75 (cihazda denenecek) | 13 Kasım |
| G-055 | PlayerScreen 3902 → 3085 satır: çift ekran, video yüzeyi, göstergeler, hata katmanı, uyku zamanlayıcısı ayrı dosyalarda — PR #74 (cihazda denenecek) | 13 Kasım |
| G-054 | MainViewModel 5 parçaya bölündü (ui/vm/: arama, kategori/ebeveyn, EPG önbelleği, hesap, kanal geçişi); 2628 → 2185 satır, ekranlar değişmedi — PR #73 | 13 Kasım |
| G-058 | Film/dizide takılma bekçisi: ilk kareden sonra 15 sn takılınca kalınan saniyeden yeniden bağlanıyor — PR #72 | 13 Kasım |
| G-057 | Sabit renkler tokenlara, veri katmanında sessiz hatalara log (adres/şifre yok), ana sayfada uydurma "1 / 1 Hat" ve sabit "Abonelik aktif" kaldırıldı, açılışta +18 anlık görünme — PR #71 | 13 Kasım |
| G-053 | CI her PR'da birim testlerini çalıştırıyor (100 test); CI'da çıkan saat dilimine bağlı eski test hatası düzeltildi — PR #70 | 13 Kasım |
| G-056 | İzleme ilerlemesi en fazla 500 kayıt, gereksiz yeniden ayrıştırma yok — PR #69 | 13 Kasım |
| G-052 | +18 kilidi her yerde: Tümü listesi, arama, ana sayfa, numarayla geçiş; Film/Dizi ve TV'de kilit; arka planda kilitlenir — PR #68 | 13 Kasım |
| PR #63 | Ana sayfa üst şerit ve buton taşmaları (kullanıcının PR'ı) | 13 Kasım |
| G-051 | Çökme günlüğü cihazda, Ayarlar'da "Hata raporu gönder" (adres/şifre temizlenir) — PR #67 | 13 Kasım |
| G-050 | Ebeveyn kilidi: 0000 açığı kapandı, ilk kullanımda PIN belirleniyor; yedekte içerik veritabanı yok, yedekten dönüşte liste yeniden iniyor — PR #66 | 13 Kasım |
| G-049 | Demo girişi sadece geliştirici derlemesinde — PR #65 | 13 Kasım |
| G-048 | Kayıtlı listeler ve izleme ilerlemesi R8'e dayanıklı (v1.5.1'deki kısa anahtarlar okunuyor) — PR #64 | 13 Kasım |
| R-1.5.0 | v1.5.0 (build 64) yayınlandı — imza doğrulandı (2E:5C:18:FE…6F:2D) | 9 Kasım |
| R-1.4.3 | v1.4.3 (build 63) yayınlandı — imza doğrulandı (2E:5C:18:FE…6F:2D) | 7 Kasım |
| R-1.4.2 | v1.4.2 (build 62) yayınlandı — imza doğrulandı (2E:5C:18:FE…6F:2D) | 21 Ekim |
| G-046 | Genel kontrol: TV'de hata mesajı görünür (OK = tekrar dene), sade hata metinleri, TV odak hafızası, dizide kaldığın bölüm ve sezon — PR #55 | 20 Ekim |
| G-045 | TV: kanal listesinde OK'sız geçiş, klavye OK ile açılır, kategori odağı; altyazı geri açılma düzeltmesi; film/dizi tamponu 180 sn — PR #54 | 19 Ekim |
| G-044 | Canlı yayın takılma bekçisi (uzun takılmada otomatik yeniden bağlanma) — PR #53 | 19 Ekim |
| G-043 | Ayarlar → Oynatıcı: "Canlı yayın biçimi" seçeneği (Standart / HLS) — PR #52 | 19 Ekim |
| G-042 | TV: sekmede kategorilere odak; canlıya yetişme (G-039/40/41) geri alındı + tampon iyileştirme; TV en-boy oranı — PR #51 | 19 Ekim |
| G-041 | Canlı kırpma teşhis bilgisi (geliştirici ekranı) — PR #50 | 18 Ekim |
| G-040 | Canlı açılışta sunucu yığını kırpılıyor → doğrudan ~8 sn gecikme; hızlandırma kaldırıldı; Canlıya geç = yeniden bağlan — PR #49 | 18 Ekim |
| G-039 | Canlı gecikme hedefi 8 sn (1,5×/2× hızlanarak yetişme), "Canlıya geç" en solda, canlı durum rozeti — PR #48 | 18 Ekim |
| G-038 | TV canlı: OK duraklatmıyor, saat bilgi kartıyla gizleniyor, tampon canlı, "Canlıya geç" (3→8 sn), HEVC açılış ölçümü (debug) — PR #47 | 18 Ekim |
| G-037 | Hızlı kanal değiştirmede sadece son kanala bağlanılıyor (TV), eski yeniden deneme işleri iptal — PR #46 | 18 Ekim |
| G-036 | TV: Ayarlar sol menü kayıyor, TV kutuları TV olarak öneriliyor, kanallar numara sırasında — PR #45 | 18 Ekim |
| G-033 | TV: menüden dönüşte odak hafızası, ▲▼ ile menüye kaçma engeli, film oynatıcıda zaman çubuğu odağı — PR #44 | 18 Ekim |
| G-032 | TV canlı tam ekran: menü/kanal listesi/ses-altyazı paneli kumandayla çalışıyor, ▼ hep önceki kanal, ▶ menü — PR #43 | 18 Ekim |
| R-1.4.1 | v1.4.1 (build 61) yayınlandı — imza doğrulandı (2E:5C:18:FE…6F:2D) | 18 Ekim |
| G-031 | Film/dizi arka planda duraklıyor (küçük pencere yok), canlı küçük pencerede devam; PiP kapatılınca ses kesiliyor — PR #42 | 18 Ekim |
| G-030 | Üst çubuk sıkışması, sunucu sırası varsayılan, boş devam et başlığı, tekrar eden filmler — PR #41 | 18 Ekim |
| R-1.4.0 | v1.4.0 (build 60) yayınlandı — imza doğrulandı (2E:5C:18:FE…6F:2D) | 18 Ekim |
| G-029 | Kurulu listede içerik güncellemesi arka planda, ana ekranda şerit — PR #40 | 18 Ekim |
| G-028 | Listeler önce dosyaya indiriliyor, sonra işleniyor (bağlantı kısa sürüyor) — PR #39 | 18 Ekim |
| G-026 | Oynatma listeleri arayüzü: Listelerim, ekle/düzenle/sil, hızlı geçiş, TV "Listeler" — PR #38 | 18 Ekim |
| G-025 | Oynatma listesi altyapısı: çoklu liste, liste başına ayrı veritabanı, güvenli geçiş — PR #35 | 18 Ekim |
| G-027 | Film/dizide anahtar kareye sarma, 429/5xx için yerinde kısa yeniden deneme, ölçüm logları — PR #37 | 18 Ekim |
| G-004 | Canlı TV'de kanal ilk açıldığında siyah ekran (video yüzeyi tek sahipli) — PR #7 | 17 Ekim |
| G-001 | Tam ekranda durum ve gezinme çubukları gizleniyor (tüm tam ekran yolları) — PR #8 | 17 Ekim |
| G-005 | Canlı TV varsayılan detaylı liste, EPG saatleri yerel saat, sahte ilerleme kaldırıldı — PR #9 | 17 Ekim |
| G-006 | Tam ekran evrensel arama (anlık sonuç, Türkçe uyumlu, son aramalar) — PR #10 | 17 Ekim |
| G-007 | ±10 sn göstergesi yanlarda/en üstte; döndür butonu kilitlemiyor — PR #11 | 17 Ekim |
| G-008 | Oynatıcı ayarları tek kompakt panelde (ses, altyazı, görüntü, hız) — PR #12 | 17 Ekim |
| G-010 | Ayarlar paneli içeriği görünüyor, uyku zamanlayıcısı, TV kumanda odağı — PR #13 | 18 Ekim |
| G-003 | TV canlı yayın oynatıcısında altyazı gecikmesi uygulanıyor — PR #15 | 18 Ekim |
| G-002 | Kompakt canlı yayın kartı, sahte EPG/kalite verileri kaldırıldı, üst düğmeler tek hapta — PR #14 | 18 Ekim |
| G-009 | Önizleme yüzey devri: görünüm pencereye eklenince devrediliyor — PR #16 | 18 Ekim |
| G-011 | Yayın bilgisi sadece gerçek değerleri gösteriyor (uydurma FHD/50 FPS kaldırıldı) — PR #17 | 18 Ekim |
| G-012 | Hesap ekranı: gerçek abonelik bilgileri, içerik özeti, çıkış onayı — PR #18 | 18 Ekim |
| G-013 | Ayarlar sadeleştirildi: işlevsiz ayarlar kaldırıldı, kategori ve metinler anlaşılır — PR #19 | 18 Ekim |
| G-014 | Tasarım temeli: tek vurgu rengi, renk/şekil tokenları, ortak bileşenler — PR #20 | 18 Ekim |
| G-015 | Oynatıcı ekranları tasarım kurallarına uyduruldu — PR #21 | 18 Ekim |
| G-016 | TV ekranları tasarım kurallarına uyduruldu — PR #22 | 18 Ekim |
| G-020 | İçerik ilk açılış hatası (\"Session ID must be unique\") giderildi — PR #23 | 18 Ekim |
| G-021 | v1.3.2 doğru anahtarla yeniden imzalandı (güncelleme kurulabiliyor) | 18 Ekim |
| G-022 | Akıllı altyazı içerik başına bir kez uygulanıyor, kullanıcı seçimi korunuyor | 18 Ekim |
| G-023 | Oynatıcıdaki alttan açılan sayfalar kompakt yan panele çevrildi (Daha fazla, Bölümler, Çift ekran) — PR #29 | 18 Ekim |
| G-017 | Ana sayfa, Canlı TV, Film/Dizi, Arama, Favoriler tasarım kurallarına uyduruldu — PR #31 | 18 Ekim |
| G-024 | Sabit http sunucu, şifreli bağlantı kaldırıldı, güncelleme ekranı geri tuşu, 429 yeniden deneme, güvenli eski içerik temizliği — PR #33 | 18 Ekim |
| G-018 | Ayarlar, Giriş, Liste indirme, Cihaz seçimi tasarım kurallarına uyduruldu — PR #34 | 18 Ekim |

---

## 🧑 Kullanıcının yapması gerekenler (agent'lar bunlara dokunmaz)

- [ ] **Release anahtarı:** Yayınlanan tüm sürümler hâlâ derleme bilgisayarının geçici "Android Debug"
      anahtarıyla imzalı. `jaw-release.jks` ve `keystore.properties` derleme bilgisayarına konmadı.

## ⏸️ Ertelenenler

- **Yeni logo ve uygulama simgesi:** Kullanıcı uygulamaya yeni bir isim bulacak; logo isim belli olunca tasarlanacak.
  (Şu an telefondaki simge hâlâ Android'in hazır yeşil simgesi.)
- **Güncelleyicide indirme doğrulaması** (eksik inen APK'yı kurmadan önce yakalama).
- **Samsung Tizen / LG webOS sürümü.**

## 💡 Fikirler

- G-054b (G-054 raporundan): MainViewModel'de kalan büyük bloklar (liste yönetimi + senkronizasyon ~600 satır, oynatma ~350, içerik yükleme ~200) aynı cephe yöntemiyle taşınabilir. G-060 senkronizasyona dokunduğu için G-060'tan sonra.
- G-057 notu: açılışta +18 anlık görünmeyi önleyen bekleme yalnız ilk açılışta; oynatma listesi değiştirilince kategoriler yeniden yüklenirken aynı kısa görünme olabilir. G-054'ten sonra küçük görev olarak yazılacak.
- Karar (13 Kasım, Claude): `feat/mobil-tablet-mini-oynatici` birleştirilmeyecek (main'in 206 commit gerisinde, PlayerScreen/MainViewModel'e ağır dokunuyor). Mobil/tablette ana ekrana dönünce mini oynatıcıda kesintisiz oynatma fikri G-054/G-055 bölmelerinden sonra yeniden görev olarak yazılacak.
- Karar (13 Kasım, Claude): PR #63 (ana sayfa üst şerit, buton taşmaları) main'e alındı; uydurma "1 / 1 Hat" ve sabit "Abonelik aktif" G-057 Bölüm C'de düzeltilecek.
- Karar (20 Ekim): TV canlı ana ekranındaki orta kanal listesi böyle kalacak — 1. OK önizlemede açar, 2. OK tam ekran. (G-047 iptal)

- (Referans: Extreme InfiniTV) TV raflarında odaklanan kartın komşu afişlerini önceden yükleme (kaydırma akıcılığı)
- (Referans) Canlı kanal adresi belirsizse içerik türünü (HLS / TS) sunucudan sorup doğru oynatıcı yolunu seçme; TS açılmazsa HLS ile tekrar deneme
- (Referans) Film/dizi için isteğe bağlı "VLC'de aç" (Android'de doğrudan VLC paketine yönlendirme)
- Ebeveyn kilidi PIN'ini TV'de kumandayla girme
- Çoklu profil (aynı hesapta farklı favoriler ve izleme geçmişi)
- Film/dizi oynatıcı kontrollerini G-002'deki kompakt tasarım diliyle yenileme
- Film/dizide takılma bekçisi: bağlantı sessizce kesilirse 60 sn beklemek yerine kalınan saniyeden hızlı yeniden bağlanma (canlıdaki G-044 gibi)
- Canlı 4K yayında bellek sınırı (G-045'teki film tamponu sınırı gibi; şimdilik gerek görülmedi, sorun çıkarsa)

---

Eski liste ve tamamlanan işlerin geçmişi: [docs/YAPILACAKLAR-arsiv.md](docs/YAPILACAKLAR-arsiv.md)
