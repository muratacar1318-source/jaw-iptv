package com.tivimax.player.ui.live.groups

import com.tivimax.player.data.model.LiveStream

/**
 * G-081: "Gruplarım" ve kanal sıralama için saf yardımcılar.
 * Özel gruplar kategori listelerinde "grp:<grupKimliği>" kimliğiyle temsil edilir.
 */
object LiveGroups {
    const val CATEGORY_PREFIX = "grp:"
    const val FAVORITES = "favorites"
    const val MAX_NAME_LENGTH = 40

    fun categoryIdFor(groupId: String): String = CATEGORY_PREFIX + groupId

    fun groupIdOf(categoryId: String): String? =
        if (categoryId.startsWith(CATEGORY_PREFIX)) categoryId.removePrefix(CATEGORY_PREFIX) else null

    fun isGroupCategory(categoryId: String): Boolean = categoryId.startsWith(CATEGORY_PREFIX)

    /** Kullanıcının kendi sıraladığı listeler: Favoriler ve özel gruplar. */
    fun isReorderable(categoryId: String): Boolean = categoryId == FAVORITES || isGroupCategory(categoryId)

    fun newGroupId(): String =
        java.lang.Long.toString(System.currentTimeMillis(), 36) + java.lang.Integer.toString((0..1295).random(), 36)

    fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH)

    /**
     * Listeyi kayıtlı sıraya göre dizer. Sırada olmayanlar mevcut göreli sıralarıyla sona eklenir.
     * Aynı kanal birden çok kategoride olsa bile bir kez görünür.
     */
    fun applyOrder(list: List<LiveStream>, order: List<String>): List<LiveStream> {
        val unique = list.distinctBy { it.streamId }
        if (order.isEmpty() || unique.size < 2) return unique
        val rank = HashMap<String, Int>(order.size * 2)
        order.forEachIndexed { index, id -> if (!rank.containsKey(id)) rank[id] = index }
        return unique.sortedBy { rank[it.streamId.toString()] ?: Int.MAX_VALUE }
    }

    /**
     * Ekranda görünen kanalların yeni sırasını tam listeye işler. Görünmeyen (kilitli ya da artık sunucuda
     * olmayan) kimlikler yerinde kalır, silinmez; görünenler kendi yuvalarına yeni sırayla yerleşir.
     */
    fun mergeVisibleOrder(fullIds: List<String>, visibleOrdered: List<String>): List<String> {
        val visibleSet = visibleOrdered.toHashSet()
        val iterator = visibleOrdered.iterator()
        val result = ArrayList<String>(fullIds.size + visibleOrdered.size)
        for (id in fullIds) {
            if (id in visibleSet) {
                if (iterator.hasNext()) result.add(iterator.next())
            } else {
                result.add(id)
            }
        }
        while (iterator.hasNext()) result.add(iterator.next())
        return result.distinct()
    }

    /** [index]'teki öğeyi [delta] kadar kaydırır; sınır dışına çıkmaz. */
    fun <T> move(list: List<T>, index: Int, delta: Int): List<T> {
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return list
        val mutable = list.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        return mutable
    }
}
