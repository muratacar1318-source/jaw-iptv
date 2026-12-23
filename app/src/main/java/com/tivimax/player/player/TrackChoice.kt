package com.tivimax.player.player

/** Kullanıcının elle seçtiği ses/altyazı. */
internal data class PickedTrack(val language: String, val name: String) {
    /** Oynatıcıya tercih olarak verilebilecek dil; yayıncı dili belirtmemişse null. */
    val knownLanguage: String? get() = language.takeIf { it.isNotBlank() && it != "und" }
}

/** Bir içerikte elle yapılan seçimler; alanlar boşsa ayarlar ve akıllı altyazı kuralı geçerlidir. */
internal data class TrackChoice(
    val audio: PickedTrack? = null,
    val subtitle: PickedTrack? = null,
    val subtitleOff: Boolean = false
)

internal data class TextPreference(val disabled: Boolean, val language: String?)

internal object TrackChoicePolicy {
    fun audioLanguage(choice: TrackChoice, preferred: String): String? =
        choice.audio?.knownLanguage ?: preferred.takeIf { it.isNotBlank() && it != "auto" }

    /** [ruleTurnedOff]: akıllı kural bu içerikte altyazıyı kapattı. */
    fun text(choice: TrackChoice, ruleTurnedOff: Boolean, preferred: String): TextPreference = when {
        choice.subtitleOff -> TextPreference(disabled = true, language = null)
        choice.subtitle != null -> TextPreference(disabled = false, language = choice.subtitle.knownLanguage)
        ruleTurnedOff || preferred == "none" -> TextPreference(disabled = true, language = null)
        else -> TextPreference(disabled = false, language = preferred.takeIf { it.isNotBlank() && it != "auto" })
    }

    /** Önceki bölümde seçilenin bu bölümdeki karşılığı: önce aynısı (tekse), yoksa aynı dildeki ilki. */
    fun find(tracks: List<TrackInfo>, picked: PickedTrack, normalize: (String, String) -> String): TrackInfo? {
        tracks.filter { it.language == picked.language && it.name == picked.name }.singleOrNull()?.let { return it }
        val language = normalize(picked.language, picked.name)
        if (language.isBlank()) return null
        return tracks.firstOrNull { normalize(it.language, it.name) == language }
    }
}

/**
 * Elle yapılan seçimleri uygulama açık kaldıkça taşır: dizide sonraki bölüme (dil ya da "kapalı"), canlıda yalnız
 * "altyazı kapalı" sonraki kanala. Filmde her içerik ayarlarla başlar.
 */
internal class TrackChoiceMemory {
    var current = TrackChoice()
        private set
    private var isLive = false
    private var seriesId: Int? = null
    private var liveSubtitleOff = false
    private val bySeries = HashMap<Int, TrackChoice>()

    fun startContent(isLive: Boolean, seriesId: Int?) {
        this.isLive = isLive
        this.seriesId = seriesId.takeIf { !isLive }
        current = if (isLive) TrackChoice(subtitleOff = liveSubtitleOff) else this.seriesId?.let { bySeries[it] } ?: TrackChoice()
    }

    /** [ruleChangedSubtitle]: ses değişince akıllı kural altyazıyı da değiştirdi; eski altyazı seçimi artık geçersiz. */
    fun pickAudio(track: PickedTrack, ruleChangedSubtitle: Boolean) = update(
        if (ruleChangedSubtitle) TrackChoice(audio = track) else current.copy(audio = track)
    )

    fun pickSubtitle(track: PickedTrack) = update(current.copy(subtitle = track, subtitleOff = false))

    fun turnSubtitleOff() = update(current.copy(subtitle = null, subtitleOff = true))

    /** Ayarlardaki dil değişti: en yeni istek odur. */
    fun clear() {
        current = TrackChoice()
        liveSubtitleOff = false
        bySeries.clear()
    }

    private fun update(choice: TrackChoice) {
        current = choice
        if (isLive) liveSubtitleOff = choice.subtitleOff
        seriesId?.let { bySeries[it] = choice }
    }
}
