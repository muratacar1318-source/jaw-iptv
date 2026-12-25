package com.tivimax.player.data.m3u

import java.util.Locale

/**
 * M3U kanal ve film kimliği adresten üretilir ([M3uParser.stableId]); sağlayıcı adresteki şifreyi ya da sunucuyu
 * değiştirince aynı kanal yeni kimlik alır ve favorileri boşa düşer. Bu sınıf, kullanıcının kayıtlarındaki eski
 * kimlikleri yeni listedeki karşılıklarıyla eşler.
 *
 * Emin olunmayan kayıt eşlenmez: sırasıyla ad + adresin son parçası, ad + grup, yalnız ad aranır ve ancak yeni
 * listede tek karşılığı varsa kabul edilir.
 */
class M3uIdMatcher(old: List<Item>) {

    class Item(val id: Int, val name: String, val group: String, val address: String)

    private val missing = old.associateByTo(HashMap()) { it.id }
    private val wantedNames = old.mapTo(HashSet()) { nameKey(it.name) }
    private val candidates = HashMap<String, MutableList<Item>>()

    /** Yeni listedeki her kayıt için çağrılır; yalnız adı aranan kayıtlar bellekte tutulur. */
    fun offer(item: Item) {
        missing.remove(item.id)
        val name = nameKey(item.name)
        if (name in wantedNames) candidates.getOrPut(name) { ArrayList(1) }.add(item)
    }

    /** Eski kimlik -> yeni kimlik. Kimliği değişmeyen ve karşılığı bulunamayan kayıtlar yer almaz. */
    fun result(): Map<Int, Int> {
        val moved = HashMap<Int, Int>()
        for (old in missing.values) {
            val sameName = candidates[nameKey(old.name)] ?: continue
            val match = sameName.singleOrNull { lastSegment(it.address) == lastSegment(old.address) }
                ?: sameName.singleOrNull { it.group == old.group }
                ?: sameName.singleOrNull()
                ?: continue
            moved[old.id] = match.id
        }
        return moved
    }

    private companion object {
        fun nameKey(name: String): String = name.trim().lowercase(Locale.ROOT)

        /** Adresin sorgusuz son parçası ("…/kullanıcı/şifre/123.ts" -> "123.ts"): şifre değişince aynı kalır. */
        fun lastSegment(address: String): String =
            StreamAddress.parse(address).url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
    }
}
