# G-081 — Kanalları sıralama ve "Gruplarım" (özel kanal grupları)

- **Öncelik:** 🟡
- **Agent dağılımı:** Tek agent.
- **Branch:** `feat/kanal-siralama-gruplar` (main'den aç)
- **Commit mesajı:** `feat(canlı): kendi kanal gruplarını oluşturma ve kanalları sıralama`
- **Dokunulabilecek dosyalar** (`app/src/main/java/com/tivimax/player/` altına göre):
  - `data/preferences/UserPreferences.kt` (yalnız yeni anahtarlar/fonksiyonlar)
  - `ui/MainViewModel.kt` ve/veya ilgili `ui/vm/*` (kategori/kanal listesi akışına grup ve sıra uygulama)
  - Canlı TV kategori listeleri ve kanal satırları: `ui/live/**`, `ui/tv/TvLiveScreen.kt`, `ui/components/CategorySidebar.kt`,
    `ui/components/CategoryManagementDialog.kt`, `ui/player/components/*` içindeki kanal listesi paneli (yalnız grup/sıra gösterimi)
  - yeni `ui/live/groups/*` (diyaloglar)
  - Rapor: bu dosyanın en altı. `YAPILACAKLAR.md`'ye DOKUNMA.

## İstenen
1. **Gruplarım:** Kullanıcı adlandırılmış kanal grupları oluşturur (ör. "Spor", "Haber"). Gruplar canlı TV kategori listesinde
   "Favoriler"in hemen altında, sabitlenmiş (pinned) kategorilerden önce görünür; içinde yalnız eklenen kanallar.
2. **Kanalı gruba ekleme/çıkarma:** kanal satırında telefonda uzun basış, TV'de OK'a uzun basış (veya mevcut kanal menüsü
   varsa ona) → "Gruba ekle" (grup listesi + "Yeni grup") ve kanal gruptaysa "Gruptan çıkar".
3. **Grup yönetimi:** "Gruplarım" kategorisinde ya da mevcut `CategoryManagementDialog` içinde: yeniden adlandır, sil (onaylı),
   grup sırası.
4. **Sıralama:** Favoriler ve her özel grup içinde "Sırala" kipi: kanal seçilir (OK), ▲/▼ ile taşınır (TV) / telefonda
   yukarı-aşağı ok düğmeleri, OK veya "Bitti" ile bırakılır. Sıra kalıcıdır. Sunucu kategorilerinin içi sunucu sırasında kalır.
5. **Saklama:** DataStore, mevcut kişisel anahtar deseniyle **oynatma listesi + profil başına** (favoriler gibi). JSON:
   `[{id, name, channelIds:[...]}]` ve favori sırası için `favoriteLiveOrder: [ids]`. Veritabanı şeması değişmez.
6. Kanal listesi sunucudan yenilenince artık olmayan kanal kimlikleri gruptan sessizce düşer (silinmez, gösterilmez).
7. Kanal değiştirme (▲/▼, rakam tuşu) özel grup açıkken o grubun sırasını izler (mevcut kategori içi geçiş mantığı).
8. Ebeveyn kilidi: kilitli kategorideki kanal gruba eklenebilir ama kilit açık değilse grupta görünmez (mevcut süzgeçle).

## Arayüz
- Metinler: "Gruplarım", "Gruba ekle", "Yeni grup", "Gruptan çıkar", "Sırala", "Bitti", "Grubu sil", "Yeniden adlandır".
- `docs/TASARIM-KURALLARI.md`: `JawButton`, `JawChoiceChip`, odak çerçevesi `Accent`. TV'de her diyalog kumandayla
  tamamen kullanılabilir, Geri tuşu diyalogu kapatır, açılınca odak ilk öğede.
- Hafiflik: grup/sıra uygulama liste başına bir kez, `Dispatchers.Default`'ta; kaydırırken yeniden hesap yok.

## 🚫 DOKUNMA
Veritabanı şeması, `XtreamRepository`, oynatıcı oynatma mantığı (`TiviPlayerManager`), `AutoUpdateManager`, imza ayarları,
`.github/workflows/`, sürüm numarası. Release yapma.

## Kontrol
- Gradle çalıştırma (CI derler). Push et, PR aç (gövde Türkçe, sonunda Claude Code satırı).
- Raporda TV ve telefon yolunu ayrı ayrı nasıl kontrol ettiğini yaz.

## Agent raporu
- **Durum:** Uygulandı, PR açıldı (main'e alınmadı, sürüm numarası değişmedi). Gradle çalıştırılmadı; derlemeyi CI yapar.
- **Saklama:** `UserPreferences` içinde ayrı blok: `live_channel_groups_json` (`[{id,name,channelIds}]`) ve
  `favorite_live_order_json` (`[ids]`), `personalKey` ile oynatma listesi + profil başına. Liste silinince bu anahtarlar da silinir.
  Veritabanı şeması değişmedi.
- **ViewModel (tek blok, `allLiveStreams`'ten hemen sonra):** `liveChannelGroups`, `liveGroupStreams` (kimlik → kanal haritası
  üzerinden, `Dispatchers.Default`'ta, liste başına bir kez), `liveGroupCategories` ("grp:<id>" kimlikli satırlar), grup oluştur /
  yeniden adlandır / sil / taşı, kanal ekle-çıkar, `saveLiveChannelOrder`. Kilitli kategoriler süzülmüş listeden kurulduğu için
  kilit açık değilken gruptaki kilitli kanal görünmez; sunucuda artık olmayan kimlikler sessizce düşer (kayıttan silinmez).
  Favoriler kayıtlı sıraya göre dizilir. Özel grup açıkken `liveStreams` grubun sırasıdır; bu yüzden CH+/CH− ve ▲/▼ geçişi grup
  sırasını izler. `loadLiveStreams` grup kimliğini sunucu kategorisi sanmaz.
- **Saf yardımcılar:** `ui/live/groups/LiveGroups.kt` (sıra uygulama, görünenleri tam listeye işleme, taşıma).
- **Arayüz:** `ui/live/groups/LiveGroupDialogs.kt` ("Gruba ekle", "Yeni grup", "Gruptan çıkar", "Gruplarım" yönetimi, "Grubu sil"
  onayı, "Yeniden adlandır") ve `ChannelReorderPane.kt` ("Sırala" kipi). Sıra kip içinde yerel listede değişir, "Bitti"/Geri/ekran
  kapanınca bir kez kaydedilir.
- **TV yolu (`TvLiveScreen`):** Sol listede "Son İzlenenler"in altındaki ayraçtan sonra "Gruplarım" satırı (yönetimi açar) ve
  gruplar, sonra sabitlenmiş ve diğer kategoriler. Kanalda OK'a uzun bas → mevcut hızlı işlem penceresinde "Gruba ekle".
  Favoriler/grup açıkken başlıkta "Sırala": kanal OK ile seçilir, ▲/▼ ile taşınır, OK ile bırakılır; Geri önce seçimi bırakır,
  sonra kipten çıkar; odak kanal listesine döner. Diyaloglar açılınca odak ilk öğede, Geri kapatır. Kip/diyalog açıkken rakam ve
  CH tuşları ekran tarafından yakalanmaz.
- **Telefon yolu:** Dikey düzende çip satırında Favoriler'den sonra gruplar ve "Gruplarım" çipi; "Kategoriler" alt sayfasında
  gruplar en üstte. Kanala basılı tut → menüde "Gruba ekle" (kompakt, ızgara, detaylı kartların üçü). Favoriler/grupta listenin
  üstünde "Sırala" düğmesi; satırlarda yukarı/aşağı ok düğmeleri ve "Bitti". Geniş (yatay/tablet) düzende de aynı: sol listede
  "Gruplarım" + gruplar, kanal satırına uzun bas → "Gruba ekle", başlıkta sıralama simgesi.
- **Oynatıcı paneli:** Rehber panelinde Favoriler'in altında gruplar (yalnız gösterim, grup sırasıyla).
- **Kontrol:** Kod incelemesiyle kontrol edildi (cihazda denenmedi). Denenmesi gerekenler: TV'de uzun basışla gruba ekleme ve
  yeni grup adı girme (klavye OK ile açılır), Sırala kipinde ▲/▼ taşıma ve odak, Geri davranışı; telefonda basılı tutma menüsü,
  ok düğmeleriyle sıralama; ebeveyn kilidi kapalıyken gruptaki +18 kanalın görünmemesi; grup açıkken CH+/CH− sırası;
  profil/liste değişince grupların ayrı olması.
- **Kapsam dışı bırakılanlar:** Raf düzeni (`ShelfLiveLayout`), tam ekran TV rehberi (`TvEpgGridScreen`) ve `TvPlayerOverlay`
  görevin dokunulabilir dosyaları arasında olmadığı için gruplar orada gösterilmiyor. `CategoryManagementDialog`'a dokunulmadı
  (yönetim "Gruplarım" satırından açılıyor).
