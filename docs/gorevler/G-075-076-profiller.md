# G-075 + G-076 — Profiller (altyapı + ekranlar)

v2.0.0, Faz 3 (docs/v2-PLANI.md). Agent dağılımı: tek agent, sırayla önce G-075 sonra G-076.

## Amaç
Aynı hesapta (ve aynı oynatma listesinde) birden çok kişi: her profilin kendi favorileri, izleme ilerlemesi,
son kanalları, arama geçmişi, sabitlenmiş kategorileri olur. Çocuk profilinde +18 içerik hiç görünmez.
**Mevcut kullanıcının hiçbir verisi kaybolmaz.**

## G-075 — Altyapı

1. `data/profile/Profile.kt`:
   `data class Profile(val id: String, val name: String, val colorIndex: Int = 0, val isKids: Boolean = false)`.
   Ana profil kimliği sabit: `const val MAIN_PROFILE_ID = "main"`, adı "Ana profil".
2. `data/profile/ProfileRepository.kt` (PlaylistRepository'deki Gson + DataStore deseniyle):
   - Anahtarlar GLOBAL (oynatma listesinden bağımsız): `profiles_json`, `active_profile_id`, `ask_profile_on_start` (Boolean, varsayılan true).
   - `profilesFlow`: kayıtlı liste; liste boşsa `[Profile(MAIN_PROFILE_ID, "Ana profil")]` döner (yazmadan).
   - `activeProfileIdFlow` (varsayılan `main`; silinmiş bir kimlik kayıtlıysa `main`'e düşer), `activeProfileFlow`.
   - `add(name, colorIndex, isKids)` (en fazla 5 profil; kimlik `UUID.randomUUID().toString().take(8)`),
     `update(profile)`, `remove(id)` (ana profil silinemez; aktif olan silinirse `main` aktif olur), `setActive(id)`.
   - JSON okunamazsa `logSilentFailure` + varsayılan liste (PlaylistRepository'deki gibi).
3. `UserPreferences`:
   - Yeni saf fonksiyon (companion): `fun personalKey(base: String, playlistId: String, profileId: String): String`
     = `keyFor(base, playlistId)` eğer `profileId == "main"` ya da boşsa; değilse `keyFor(base, playlistId) + "__p_" + profileId`.
     **Ana profil eski anahtarları aynen kullanır → taşıma gerekmez, veri kaybı olmaz.**
   - Kişisel anahtarlar (yalnız bunlar profile bağlanır): `fav_live`, `fav_vod`, `fav_series`, `watch_progress_json`,
     `recent_live_channels_json`, `recent_searches_json`, `last_played_stream_id`, `pinned_categories`.
     Hesap/liste anahtarları (`exp_date`, `status`, `is_playlist_synced`, `locked_categories`, `parental_pin` vb.) DEĞİŞMEZ.
   - Bu anahtarları okuyan akışlar `activePlaylistIdFlow` yerine `combine(activePlaylistIdFlow, activeProfileIdFlow)`
     üzerinden `flatMapLatest` ile kurulur; yazan fonksiyonlar o anki profil kimliğini okuyup `personalKey` kullanır.
     `activeProfileIdFlow` UserPreferences'ta da okunabilmeli (aynı `active_profile_id` anahtarı; döngüsel bağımlılık kurma).
   - `suspend fun clearProfileData(profileId: String)`: anahtar adı `__p_<profileId>` ile biten bütün kayıtları siler
     (ana profil için hiçbir şey yapmaz). `ProfileRepository.remove` bunu çağırır.
4. Çocuk profili: `isKids == true` iken +18 kategoriler (mevcut +18/kilit mantığı — G-052) **her yerde gizli**;
   kilit açma diyaloğu hiç gösterilmez. Mevcut kilit kontrolünün kullandığı tek noktaya "aktif profil çocuk mu" koşulu eklenir.
5. Birim testleri (`app/src/test/.../data/profile/ProfileTest.kt`):
   - `personalKey("fav_live","default","main") == "fav_live"`; `("fav_live","default","ab12") == "fav_live__p_ab12"`;
     `("fav_live","pl9","ab12") == "fav_live__pl9__p_ab12"`; `("fav_live","pl9","main") == "fav_live__pl9"`.
   - Boş JSON → tek ana profil; bozuk JSON → tek ana profil; 6. profil eklenemez; ana profil silinemez
     (saf yardımcı fonksiyonlarla test et; DataStore'u testte açma).

## G-076 — Ekranlar

Tasarım: DESIGN.md (Grafit) + docs/TASARIM-KURALLARI.md; yalnız `ui/design` tokenları ve `JawButton`, `JawChoiceChip`,
`dpadFocusable` gibi mevcut bileşenler. Sabit `Color(0x…)` yazma. Profil renkleri için `JawDesign.kt`'ye
`val ProfileColors: List<Color>` (6 renk: #E8A33D, #4CC38A, #5B9BF0, #C77DDB, #E8655A, #9AA0A6) eklenir — tek istisna bu.

1. **Profil rozeti:** profilin adının ilk harfi, `ProfileColors[colorIndex]` dolgulu daire, harf koyu (`JawColors.OnAccent`).
2. **Profil seçici ekranı** (`ui/profile/ProfileSelectScreen.kt`): "Kim izliyor?" başlığı, profiller yatayda büyük rozet
   (telefonda 72dp, TV'de 96dp) + ad, sonda "Profil ekle" (5'ten azsa). TV'de kumandayla gezilir, ilk odak son kullanılan profil.
   Açılışta yalnız **2+ profil varsa ve `ask_profile_on_start` açıksa** gösterilir (giriş sonrası, ana ekrandan önce).
   Tek profil varken hiçbir yerde görünmez.
3. **Üst çubuk:** 2+ profil varsa sağdaki ikonların yanında küçük (32dp görünen, 48dp dokunma) aktif profil rozeti;
   dokununca profil seçici açılır.
4. **Ayarlar → "Profiller"** bölümü (Görünüm'den önce): liste, ekle, düzenle (ad, 6 renkten biri, "Çocuk profili" anahtarı),
   sil (onay diyaloğu: "<ad> profili ve favorileri, izleme geçmişi silinsin mi?"), "Açılışta profil sor" anahtarı.
   Ad boş olamaz, en fazla 20 karakter. Ana profil silinemez (sil düğmesi yok), adı değiştirilebilir.
5. Profil değişince: favoriler, devam et rafı, son kanallar yeni profile göre anında yenilenir (akışlar zaten profil
   kimliğine bağlı); oynatma devam eder.
6. Bütün metinler sade Türkçe; geri tuşu BackHandler ile (Android 13+ tahmini geri; KEYCODE_BACK kullanma).

## Kabul ölçütü
- Güncellemeden sonra mevcut favoriler/ilerleme "Ana profil"de aynen durur (personalKey testi).
- Profil ekle → favori ekle → ana profile geç: favori görünmez; geri dön: görünür.
- Çocuk profilinde +18 kategori listede, aramada, ana sayfada yok.
- `./gradlew compileDebugKotlin testDebugUnitTest` geçer.
