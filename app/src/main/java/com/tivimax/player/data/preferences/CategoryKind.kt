package com.tivimax.player.data.preferences

/** Kategori türü. Sunucular aynı numarayı kanal, film ve dizi kategorilerinde ayrı ayrı kullanabilir. */
enum class CategoryKind(private val prefix: String) {
    LIVE("live"), MOVIE("vod"), SERIES("series");

    /** Türüyle birlikte tekil anahtar; verilen adların ve görülmüş kategorilerin kaydında kullanılır. */
    fun nameKey(categoryId: String): String = "$prefix:$categoryId"
}

/**
 * Listede şimdiye dek görülmüş kategorilerin kaydı. Kayıt kalıcıdır: bir güncellemede kaybolup sonra dönen kategori
 * yeni sayılmaz, kullanıcının görünür yaptığı kategori yeniden gizlenmez.
 */
object SeenCategories {
    /** Bu işaretli türün ilk gelen kategorileri yeni sayılmaz (listenin adresi ya da hesabı değişti). */
    private const val RESTART = "*"

    val restarted: Set<String> = CategoryKind.entries.mapTo(HashSet()) { it.nameKey(RESTART) }

    data class Update(val record: Set<String>, val added: Set<String>)

    /**
     * [seen]: bu güncellemede gelenler; [existing]: veritabanında duranlar (kayıt tutulmaya başlamadan önce inmiş olabilir).
     * İlk kurulumda hiçbiri yeni değildir. Gizleme kaydı türler arasında ortak olduğu için kimliği başka türde de
     * kullanılan kategori yeni sayılmaz; yoksa kullanıcının açık tuttuğu öteki kategori de gizlenirdi.
     */
    fun register(
        record: Set<String>,
        seen: Map<CategoryKind, Collection<String>>,
        existing: Map<CategoryKind, Collection<String>>
    ): Update {
        var next = record
        val added = LinkedHashSet<String>()
        for ((kind, ids) in seen) {
            val current = ids.filterTo(LinkedHashSet()) { it.isNotBlank() && it != "all" }
            if (current.isEmpty()) continue
            val prefix = kind.nameKey("")
            val restart = kind.nameKey(RESTART)
            val known = existing[kind].orEmpty().filterTo(HashSet()) { it != "all" }
            record.forEach { if (it.startsWith(prefix)) known.add(it.removePrefix(prefix)) }
            if (restart in record) {
                next = next.filterNotTo(HashSet()) { it.startsWith(prefix) }
            } else {
                if (known.isNotEmpty()) {
                    val others = CategoryKind.entries.filter { it != kind }
                    current.filterTo(added) { id ->
                        id !in known && others.none { other ->
                            other.nameKey(id) in record || id in existing[other].orEmpty() || id in seen[other].orEmpty()
                        }
                    }
                }
                next = next + known.map { kind.nameKey(it) }
            }
            next = next + current.map { kind.nameKey(it) }
        }
        return Update(next, added)
    }
}
