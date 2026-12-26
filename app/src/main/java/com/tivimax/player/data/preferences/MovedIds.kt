package com.tivimax.player.data.preferences

/** M3U listesinde kanalın ya da filmin kimliği değişince kişisel kayıtlardaki eski kimlikleri yenileriyle değiştirir. */
internal object MovedIds {

    /** Sıra korunur; aynı kimliğe dönüşen kayıtlar teke iner. */
    fun inTexts(ids: Collection<String>, moved: Map<Int, Int>): List<String> =
        ids.map { id -> id.toIntOrNull()?.let { moved[it] }?.toString() ?: id }.distinct()

    fun inNumbers(ids: List<Int>, moved: Map<Int, Int>): List<Int> = ids.map { moved[it] ?: it }.distinct()

    fun inGroups(groups: List<LiveChannelGroup>, moved: Map<Int, Int>): List<LiveChannelGroup> =
        groups.map { it.copy(channelIds = inTexts(it.channelIds, moved)) }

    /** İki kayıt aynı filme dönüşürse en son izlenen kalır. */
    fun inProgress(progress: Map<String, WatchProgress>, moved: Map<Int, Int>): Map<String, WatchProgress> {
        val result = LinkedHashMap<String, WatchProgress>()
        for ((key, value) in progress) {
            val newId = key.toIntOrNull()?.let { moved[it] }
            val newKey = newId?.toString() ?: key
            val newValue = if (newId != null) value.copy(streamId = newId) else value
            val existing = result[newKey]
            if (existing == null || existing.timestamp < newValue.timestamp) result[newKey] = newValue
        }
        return result
    }
}
