package com.tivimax.player.ui.vm

import com.tivimax.player.data.epg.XmltvParser
import com.tivimax.player.data.local.dao.EpgProgramMatch
import com.tivimax.player.data.local.entity.EpgProgramEntity
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Aramada bulunan program. [channels]: programı veren kanallar (HD, yedek…); ilki açılır. */
data class ProgramResult(
    val program: EpgProgramEntity,
    val channels: List<LiveStream>
) {
    val channel: LiveStream get() = channels.first()
}

/** "Şimdi yayında" rafındaki kanal ve oynayan programı. */
data class OnNowItem(
    val channel: LiveStream,
    val program: EpgProgramEntity
) {
    /** Programın geçen kısmı (0..1). */
    fun progressAt(nowMs: Long): Float {
        val length = program.endMs - program.startMs
        return if (length <= 0L) 0f else ((nowMs - program.startMs).toFloat() / length).coerceIn(0f, 1f)
    }
}

/** Program arama ve "Şimdi yayında" seçimi (saf; birim testli). */
object ProgramDiscovery {
    const val MAX_RESULTS = 60
    const val MAX_ON_NOW = 20

    private const val FAVORITE_QUOTA = 8
    private const val RECENT_QUOTA = 6
    private const val CATEGORY_QUOTA = 4
    private const val TOP_CATEGORIES = 3
    private const val MAX_FAVORITES = 150
    private const val MAX_PER_CATEGORY = 80

    private val COUNTRY_PREFIX = Regex("^\\W*[a-z]{2,3}\\s*[:|]\\s*")
    private val BACKUP = Regex("\\b(?:yedek|backup|alternatif)\\s*\\d*\\b")
    private val QUALITY = Regex("\\b(?:u?hd|fhd|qhd|sd|[48]k|hevc|h\\.?26[45]|raw|(?:720|1080|2160)[pi]?|\\d{2,3}\\s?fps)\\b")

    /** Kalite, yedek ve ülke eki atılmış kanal adı: "TR: TRT 1 FHD (Yedek 2)" ile "TRT 1" aynı kanaldır. */
    fun baseChannelName(name: String): String {
        val plain = plainName(name)
        return plain.replace(COUNTRY_PREFIX, "").replace(BACKUP, " ").replace(QUALITY, " ")
            .filter { it.isLetterOrDigit() }
            .ifEmpty { plain }
    }

    // Bazı listeler kaliteyi üst simgeyle yazar ("ᴴᴰ"); NFKC onu düz harfe çevirir
    private fun plainName(name: String): String =
        TurkishStringNormalizer.normalize(Normalizer.normalize(name, Normalizer.Form.NFKC))

    fun epgIdOf(channel: LiveStream): String = channel.epgChannelId?.let { XmltvParser.normalizeChannelId(it) }.orEmpty()

    /** Rehber kimliği → o rehberi kullanan kanallar; yedekler sona kalır, kalanı liste sırasındadır. */
    fun channelsByEpgId(channels: List<LiveStream>): Map<String, List<LiveStream>> {
        val byId = HashMap<String, MutableList<LiveStream>>()
        for (channel in channels) {
            val id = epgIdOf(channel)
            if (id.isNotEmpty()) byId.getOrPut(id) { ArrayList(2) }.add(channel)
        }
        return byId.mapValues { (_, list) ->
            if (list.size == 1) list else list.sortedBy { BACKUP.containsMatchIn(plainName(it.name)) }
        }
    }

    /**
     * Bulunan satırları sonuçlara çevirir; [matches] başlangıca göre sıralı gelir. Aynı anda başlayan aynı ad,
     * aynı kanalın başka kalitesinde ya da yedeğinde de varsa tek sonuç olur.
     */
    fun merge(
        matches: List<EpgProgramMatch>,
        channelsOf: (String) -> List<LiveStream>,
        limit: Int = MAX_RESULTS
    ): List<Pair<EpgProgramMatch, List<LiveStream>>> {
        class Source(val channels: List<LiveStream>, val baseName: String)

        val sources = HashMap<String, Source>()
        val merged = LinkedHashMap<String, Pair<EpgProgramMatch, List<LiveStream>>>()
        for (match in matches) {
            val source = sources.getOrPut(match.channelEpgId) {
                val channels = channelsOf(match.channelEpgId)
                Source(channels, channels.firstOrNull()?.let { baseChannelName(it.name) }.orEmpty())
            }
            if (source.channels.isEmpty()) continue
            val key = "${match.startMs / 60_000L}|${source.baseName}|${TurkishStringNormalizer.normalize(match.title)}"
            val existing = merged[key]
            if (existing != null) {
                merged[key] = existing.first to (existing.second + source.channels).distinctBy { it.streamId }
            } else if (merged.size < limit) {
                merged[key] = match to source.channels
            }
        }
        return merged.values.toList()
    }

    /** İzleme sayısı tutulmadığı için en çok izlenen kategoriler son izlenenlerden ve favorilerden çıkarılır. */
    fun topCategories(favorites: List<LiveStream>, recents: List<LiveStream>, max: Int = TOP_CATEGORIES): List<String> {
        val weights = LinkedHashMap<String, Int>()
        recents.forEach { weights[it.categoryId] = (weights[it.categoryId] ?: 0) + 2 }
        favorites.forEach { weights[it.categoryId] = (weights[it.categoryId] ?: 0) + 1 }
        return weights.entries.sortedByDescending { it.value }.take(max).map { it.key }
    }

    /** Rafa girebilecek kanallar, kaynak kaynak: favoriler, son izlenenler, sonra kategoriler. */
    fun onNowSources(
        favorites: List<LiveStream>,
        recents: List<LiveStream>,
        all: List<LiveStream>
    ): List<List<LiveStream>> {
        val categories = topCategories(favorites, recents)
        val byCategory = categories.associateWith { ArrayList<LiveStream>() }
        if (categories.isNotEmpty()) {
            for (channel in all) {
                val list = byCategory[channel.categoryId] ?: continue
                if (list.size < MAX_PER_CATEGORY && !channel.epgChannelId.isNullOrBlank()) list.add(channel)
            }
        }
        return listOf(favorites.take(MAX_FAVORITES), recents) + categories.map { byCategory.getValue(it) }
    }

    /** Her kaynaktan payı kadar, yer kalırsa sırayla fazlası alınır; aynı kanalın başka kalitesi ikinci kez girmez. */
    fun pickOnNow(
        sources: List<List<LiveStream>>,
        programs: Map<String, EpgProgramEntity>,
        limit: Int = MAX_ON_NOW
    ): List<OnNowItem> {
        val picked = ArrayList<OnNowItem>()
        val seenEpgIds = HashSet<String>()
        val seenNames = HashSet<String>()

        fun take(source: List<LiveStream>, quota: Int) {
            var taken = 0
            for (channel in source) {
                if (taken >= quota || picked.size >= limit) return
                val epgId = epgIdOf(channel)
                val program = programs[epgId]?.takeIf { it.title.isNotBlank() } ?: continue
                val name = baseChannelName(channel.name)
                if (epgId in seenEpgIds || name in seenNames) continue
                seenEpgIds += epgId
                seenNames += name
                picked += OnNowItem(channel, program)
                taken++
            }
        }
        sources.forEachIndexed { index, source ->
            take(source, when (index) { 0 -> FAVORITE_QUOTA; 1 -> RECENT_QUOTA; else -> CATEGORY_QUOTA })
        }
        sources.forEach { take(it, limit) }
        return picked
    }
}

/** Program saatleri: "Şimdi", "Bugün 20.00", "Yarın 21.30", "Cuma 21.30" (saf; birim testli). */
object ProgramTimeText {
    private val DAYS = listOf("Pazar", "Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi")

    fun label(startMs: Long, endMs: Long, nowMs: Long, zone: TimeZone = TimeZone.getDefault()): String {
        if (nowMs in startMs until endMs) return "Şimdi"
        val start = calendar(startMs, zone)
        val day = calendar(nowMs, zone)
        val time = clock(start)
        if (isSameDay(start, day)) return "Bugün $time"
        day.add(Calendar.DAY_OF_YEAR, 1)
        if (isSameDay(start, day)) return "Yarın $time"
        return "${DAYS[start.get(Calendar.DAY_OF_WEEK) - 1]} $time"
    }

    fun range(startMs: Long, endMs: Long, zone: TimeZone = TimeZone.getDefault()): String =
        "${clock(calendar(startMs, zone))} – ${clock(calendar(endMs, zone))}"

    private fun calendar(ms: Long, zone: TimeZone): Calendar =
        Calendar.getInstance(zone, Locale.ROOT).apply { timeInMillis = ms }

    private fun clock(time: Calendar): String =
        String.format(Locale.ROOT, "%02d.%02d", time.get(Calendar.HOUR_OF_DAY), time.get(Calendar.MINUTE))

    private fun isSameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}
