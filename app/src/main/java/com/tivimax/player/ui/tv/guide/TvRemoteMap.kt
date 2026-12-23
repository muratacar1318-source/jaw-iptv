package com.tivimax.player.ui.tv.guide

/** Yayın tam ekranken bir kumanda tuşuna verilebilen işler. [id] ayarlarda saklanır, değiştirilmez. */
enum class TvRemoteAction(val id: String, val label: String, val description: String = "") {
    NONE("none", "Boş", "Tuş bir şey yapmaz"),
    NEXT_CHANNEL("next", "Sonraki kanal"),
    PREVIOUS_CHANNEL("previous", "Önceki kanal"),
    LAST_CHANNEL("last", "Son izlenen kanal", "İki kanal arasında gidip gelir"),
    CHANNEL_LIST("channels", "Kanal listesi"),
    INFO("info", "Yayın bilgisi"),
    QUICK_MENU("menu", "Hızlı menü"),
    PROGRAM_INFO("program", "Program bilgisi"),
    GUIDE("guide", "TV rehberi"),
    SEARCH("search", "Arama"),
    PLAY_PAUSE("pause", "Duraklat ya da oynat"),
    AUDIO("audio", "Ses dili"),
    SUBTITLE("subtitle", "Altyazı"),
    ASPECT("aspect", "Görüntü boyutu"),
    FAVORITE("favorite", "Favorilere ekle ya da çıkar"),
    SLEEP("sleep", "Uyku zamanlayıcı");

    /** Tuş basılı tutulunca yalnız kanal gezme tekrarlanır; diğer işler bir basışta bir kez yapılır. */
    val canRepeat: Boolean get() = this == NEXT_CHANNEL || this == PREVIOUS_CHANNEL
}

/** İşi değiştirilebilen tuşlar. Kısa OK ve Geri sabittir; hangi ayar yapılırsa yapılsın menüye ulaşılır. */
enum class TvRemoteSlot(
    val id: String,
    val label: String,
    val key: TvKey,
    val isLong: Boolean,
    val default: TvRemoteAction
) {
    UP("up", "Yukarı", TvKey.UP, false, TvRemoteAction.NEXT_CHANNEL),
    DOWN("down", "Aşağı", TvKey.DOWN, false, TvRemoteAction.PREVIOUS_CHANNEL),
    LEFT("left", "Sol", TvKey.LEFT, false, TvRemoteAction.CHANNEL_LIST),
    RIGHT("right", "Sağ", TvKey.RIGHT, false, TvRemoteAction.LAST_CHANNEL),
    OK_LONG("ok_long", "OK", TvKey.OK, true, TvRemoteAction.QUICK_MENU),
    UP_LONG("up_long", "Yukarı", TvKey.UP, true, TvRemoteAction.NONE),
    DOWN_LONG("down_long", "Aşağı", TvKey.DOWN, true, TvRemoteAction.SEARCH),
    LEFT_LONG("left_long", "Sol", TvKey.LEFT, true, TvRemoteAction.NONE),
    RIGHT_LONG("right_long", "Sağ", TvKey.RIGHT, true, TvRemoteAction.PROGRAM_INFO),
    RED("red", "Kırmızı tuş", TvKey.RED, false, TvRemoteAction.FAVORITE),
    GREEN("green", "Yeşil tuş", TvKey.GREEN, false, TvRemoteAction.AUDIO),
    YELLOW("yellow", "Sarı tuş", TvKey.YELLOW, false, TvRemoteAction.SUBTITLE),
    BLUE("blue", "Mavi tuş", TvKey.BLUE, false, TvRemoteAction.SEARCH);

    val isColor: Boolean get() = key in TvColorKeys

    /** Tek başına okunduğunda da anlaşılan ad (ör. seçim penceresinin başlığı). */
    val fullLabel: String get() = if (isLong) "$label, basılı tutunca" else label
}

internal val TvColorKeys = setOf(TvKey.RED, TvKey.GREEN, TvKey.YELLOW, TvKey.BLUE)

/** Kullanıcının tuş düzeni; yalnız varsayılandan farklı olan tuşlar tutulur. */
data class TvRemoteMap(private val custom: Map<TvRemoteSlot, TvRemoteAction> = emptyMap()) {
    val isDefault: Boolean get() = custom.isEmpty()

    /** Yukarı ve Aşağı, kısa basışta kanal geziyor mu? Ekrandaki tuş ipucu buna bakar. */
    val canZapWithArrows: Boolean get() = action(TvRemoteSlot.UP).canRepeat && action(TvRemoteSlot.DOWN).canRepeat

    fun action(slot: TvRemoteSlot): TvRemoteAction = custom[slot] ?: slot.default

    fun action(key: TvKey, isLong: Boolean): TvRemoteAction =
        TvRemoteSlot.entries.firstOrNull { it.key == key && it.isLong == isLong }?.let { action(it) } ?: TvRemoteAction.NONE

    fun with(slot: TvRemoteSlot, action: TvRemoteAction): TvRemoteMap =
        TvRemoteMap(if (action == slot.default) custom - slot else custom + (slot to action))

    fun encode(): String = custom.entries.sortedBy { it.key.ordinal }.joinToString(";") { "${it.key.id}=${it.value.id}" }

    companion object {
        /** Bilinmeyen ya da bozuk parçalar atlanır; o tuş varsayılan işinde kalır. */
        fun decode(text: String?): TvRemoteMap = text.orEmpty().split(';').fold(TvRemoteMap()) { map, part ->
            val slot = TvRemoteSlot.entries.firstOrNull { it.id == part.substringBefore('=').trim() }
            val action = TvRemoteAction.entries.firstOrNull { it.id == part.substringAfter('=', "").trim() }
            if (slot == null || action == null) map else map.with(slot, action)
        }
    }
}
