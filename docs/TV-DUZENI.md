# TV düzeni: TiviMate ile karşılaştırma

Televizyonda ekranların yerleşimi, akışı ve kumanda tuşları TiviMate 5.3'ün herkese açık ekran görüntüleri ve
kullanım anlatımlarından çıkarıldı. Ad, logo, simge, görsel ve kod alınmadı; renk ve bitiş `DESIGN.md`'deki Grafit
tasarımıdır, simgeler Material simgeleridir. TiviMate telefon için tasarlanmadığından telefon ve tablet düzeni değişmedi.

## Ekranlar

| Bölüm | Durum |
|---|---|
| Uygulama doğrudan TV rehberiyle açılır | Yapıldı |
| Solda simge şeridi; odak gelince adlarıyla açılan ana menü (Ara, TV, Filmler, Diziler, Listem, altta Ayarlar) | Yapıldı. Bizde fazladan Ana sayfa, Profil ve Listeyi güncelle var |
| Grup sütunu: Favoriler, son izlenenler, oynatma listesi ve grupları; diğer listeler altta | Yapıldı |
| Rehber: üstte küçük yayın ve program bilgisi, altında kanal satırları ve zaman çizelgesi | Yapıldı |
| Rehberde uzun OK / Menü ile sağdan açılan seçenekler | Yapıldı |
| Tam ekranda OK: bilgi satırı, TV rehberi ve Geçmiş kartları, son kanallar, ▼ ile seçenekler | Yapıldı |
| Ana sayfa (TiviMate'te yok): üstte yerinde duran büyük vitrin, altında kayan raflar | Yapıldı. Vitrin odak almaz, imlecin durduğu kartı anlatır; odaktaki raf vitrinin altına oturur, raf sonunda "Tümünü gör" kartı vardır |
| Filmler ve Diziler: solda kategoriler, sağda afişler; sağ üstte Ara ve Sırala | Yapıldı. Tek düzen budur; isteyen Ayarlar > Görünüm'den Raflar düzenine geçer |
| Tam ekranda uzun OK / Menü: altta hızlı menü | Yapıldı |
| Tam ekranda ◀: kanal listesi, kanalın program akışı, küçülen yayın | Yapıldı |
| Çoklu ekran | 2 ekran (TiviMate'te daha fazla) |
| Ayarlar: solda bölümler, Kumanda bölümü | Yapıldı. Sıra telefon ve tablette de aynı: Listelerim, Hesabım, Profiller, Oynatıcı, Görünüm, Kumanda (yalnız TV), Ebeveyn Kilidi, Uygulama ve Destek (bölümde durunca içeriği açılır; yön tuşlarının, basılı tutmanın ve renkli tuşların tam ekrandaki işi seçilebilir) |
| Listeyi belirli aralıkla kendiliğinden güncelleme | Yapıldı (Ayarlar > Listelerim, elle güncelleme de orada; varsayılan her gün, kapatılabilir, uygulama açıkken çalışır) |

## Kumanda

Tam ekran sütunundaki ▲▼◀▶ ve uzun basışlar ilk düzendir; Ayarlar > Kumanda'dan değiştirilir (`TvRemoteMap`). OK, Menü ve Geri sabittir.

| Tuş | Tam ekran yayında | Rehberde |
|---|---|---|
| OK | Bilgi paneli | Kanalı tam ekran açar; gelecekteki programda seçenekler, arşivdeki programda geri izleme |
| Uzun OK, Menü | Hızlı menü | Kanal ya da grup seçenekleri |
| ▲ ▼ | Kanal değiştir | Satır değiştir |
| Uzun ▼ | Ara | |
| ◀ | Kanal listesi, tekrar basınca gruplar | Önceki program, en solda gruplar, sonra ana menü |
| ▶ | Önceki kanal | Sonraki program |
| Uzun ▶ | Program bilgisi | |
| Geri | TV rehberi | Gruplar, sonra ana menü |
| Uzun Geri | | Oynayan kanala döner (Android 12 ve öncesi; 13'ten sonra sistem uzun Geri'yi uygulamaya vermez) |
| Kırmızı, yeşil, sarı, mavi | Favori, ses dili, altyazı, arama | |
| Kanal +/-, sarma | Kanal değiştir | Sayfa kaydır |
| Rakamlar | Numarayla geçiş | Numarayla geçiş |

Ana menü yalnız Sol ya da Geri ile açılır; ekran değişirken kendiliğinden odak almaz (`isTvRailUnlocked`).
Filmler ve Dizilerde: kategoride durunca afişleri gelir, OK ya da ▶ afişlere geçer, Geri kategorilere döner,
Menü ya da uzun OK kategorileri düzenlemeyi açar.

Bilgi panelinde çözünürlük, kare hızı (FPS), ses biçimi ve önbellek yazar; önbellek ve FPS her saniye yenilenir.

## Olmayanlar

- Yayın kaydetme ve Kayıtlar bölümü
- İkiden fazla ekran
- TV rehberindeki tuşlara başka iş atama (tam ekranda atanabilir)
- Ses gecikmesi ayarı ve video kalitesi seçimi
- Aynı anda birden çok oynatma listesinin gruplarını göstermek (listeye geçince grupları gelir)
- Kanal listesinin içindeki eski arama kutusu kalktı; kanal araması ana menüdeki Ara'dadır
