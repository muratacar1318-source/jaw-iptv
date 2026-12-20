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
_(Agent doldurur.)_
