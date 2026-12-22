package com.tivimax.player.ui.vm

/**
 * G-034: Film/dizi ızgaralarının ve ana sayfa şeritlerinin kaydırma konumunu bellekte tutar.
 * Detay/oynatıcı ekranı açılınca ana ekran yeniden çizilir; geri dönüşte aynı konum ve (TV'de) aynı afiş odağı
 * buradan geri yüklenir. DataStore'a yazılmaz; uygulama kapanınca ya da liste değişince sıfırlanır.
 *
 * Anahtar biçimi: "vod:<kategoriId>", "series:<kategoriId>", "vod:raf", "series:raf", "home:<şerit adı>", "fav:<sekme>".
 */
class CatalogPositionStore {
    data class Saved(val firstIndex: Int, val offset: Int)

    private val positions = HashMap<String, Saved>()

    /** Detayı açılan öğenin ızgaradaki/şeritteki anahtarı (TV'de dönüşte odak ona verilir). */
    var lastOpenedItemKey: String? = null

    /** TV: raflarda açılan son öğe ("vod" / "series"). Dönüşte odak aynı afişe ya da raf başlığına verilir. */
    private val openedShelves = HashMap<String, ShelfTarget>()

    fun rememberOpenedShelf(catalog: String, target: ShelfTarget) {
        openedShelves[catalog] = target
    }

    fun openedShelf(catalog: String): ShelfTarget? = openedShelves[catalog]

    fun clearOpenedShelf(catalog: String) {
        openedShelves.remove(catalog)
    }

    fun save(key: String, firstIndex: Int, offset: Int) {
        positions[key] = Saved(firstIndex, offset)
    }

    fun get(key: String): Saved? = positions[key]

    /** Aktif liste değişince ya da oturum sıfırlanınca çağrılır. */
    fun clear() {
        positions.clear()
        lastOpenedItemKey = null
        openedShelves.clear()
    }
}

/** [itemId] null ise rafın başlığı ("Tümü") açılmıştır. */
data class ShelfTarget(val shelfId: String, val itemId: Int?) {
    /** null: odak bu rafa verilmez; [HEADER]: raf başlığı; 0 ve üstü: afiş sırası. */
    fun indexIn(shelf: String, itemIds: List<Int>): Int? = when {
        shelf != shelfId -> null
        itemId == null -> HEADER
        else -> itemIds.indexOf(itemId).takeIf { it >= 0 } ?: HEADER
    }

    companion object {
        const val HEADER = -1
        const val TOP_SHELF = "one-cikanlar"
    }
}
