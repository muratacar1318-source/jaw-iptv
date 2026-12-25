package com.tivimax.player.data.preferences

/** TV'de kumandayla gezerken ve seçerken çıkan ses. */
enum class KeySoundMode(val key: String, val label: String, val description: String) {
    OFF("off", "Kapalı", "Gezerken ve seçerken ses çıkmaz"),
    CLICK("click", "Yalnız seçince", "OK tuşuna basınca ses çıkar"),
    ALL("all", "Gezerken ve seçince", "Her tuşta ses çıkar");

    companion object {
        /** Kayıt yoksa ya da tanınmıyorsa ses kapalıdır. */
        fun fromKey(key: String?): KeySoundMode = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/** Oynatıcı düğmeleri ve bilgi paneli, tuşa ya da ekrana dokunulmayınca ne kadar ekranda kalsın? */
enum class ControlsTimeout(val key: String, val label: String, val description: String, private val percent: Int) {
    SHORT("short", "Kısa", "Hemen gizlenir", 60),
    NORMAL("normal", "Normal (önerilen)", "Canlı yayında 4 sn, film ve dizide 7 sn", 100),
    LONG("long", "Uzun", "İki kat uzun kalır", 200);

    fun scale(normalMs: Long): Long = normalMs * percent / 100

    companion object {
        fun fromKey(key: String?): ControlsTimeout = entries.firstOrNull { it.key == key } ?: NORMAL
    }
}
