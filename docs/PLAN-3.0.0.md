# JAW IPTV 3.0.0 — plan (31 Aralık 2026)

**Hedef:** Kurulumu ve içerik bulmayı belirgin biçimde kolaylaştıran büyük sürüm. Var olan hiçbir özellik kaldırılmaz.
**Karar:** Kullanıcı uyurken "3. versiyonuna yükseltecek kadar büyük güncelleme, sabaha release" dedi; kapsamı Claude seçti.
**Temel:** 2.8.2 düzeltmeleri (otomatik güncelleme, kumanda, bilgi girişi); ayrı yayınlanmadı, bu sürümün içinde. Dal `feat/3.0.0`.

| # | Özellik | Kullanıcının gördüğü | Kabul ölçütü |
|---|---|---|---|
| A | Telefondan kurulum | TV'de "Telefonla gir": karekodu okut, bilgileri telefonda yaz, TV'de liste açılsın | Sunucu yalnız ekran açıkken çalışır, adreste tek kullanımlık kod var; giriş ve liste ekleme aynı yolu kullanır |
| B | Yedekle ve geri yükle | Listeler, favoriler, gruplar, profiller, ayarlar tek dosyada; telefonda dosyayla, TV'de telefon üzerinden | Bozuk dosya hiçbir şeyi silmez; geri yüklemede tercih anahtarları tür tür doğrulanır; birim testli |
| C | Keşfet | Aramada "Programlar" (rehberde ne zaman, hangi kanalda) ve ana sayfada "Şimdi yayında" | +18 ve gizli kategoriler süzülür; arama binlerce programda arayüzü bekletmez |
| D | Sana özel ve süzgeç | İzlediklerine göre film/dizi önerisi; Filmler ve Dizilerde yıl, puan, tür süzgeci | Saf mantık birim testli; öneri izlenmiş içeriği göstermez |
| E | Dizi takibi | İzlediğin ya da favori dizine yeni bölüm gelince ana sayfada "Yeni bölümler" rafı ve kartta işaret | Yalnız gerçekten bölüm eklenince çıkar; diziyi açınca kalkar; ilk kurulumda hiçbir şey göstermez |
| F | Yenilikler ekranı | 3.0'a geçince bir kez, yeni özelliklerin kısa tanıtımı | Bir kez görünür; yeni kuruluma gösterilmez |

Kapsam dışı: film indirme, canlı yayın kaydı, oynatıcı kitaplığı yükseltmesi (gerçek cihazda deneme ister).

## Sürüm kapısı
1. Bütün birim testleri geçer. 2. Bağımsız kod incelemesi yapılır, doğrulanan bulgular düzeltilir. 3. Yayın paketi bu bilgisayarda
derlenir, imza `2E:5C…6F:2D`. 4. Yayındaki paketin özeti yereldekiyle aynıdır. Cihazda deneme yapılmaz (kullanıcı kuralı); açıkça yazılır.
