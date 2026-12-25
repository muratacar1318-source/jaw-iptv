package com.tivimax.player.data.repository

import com.google.gson.Gson
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.ShortEpgResponse

/** Sunucu yoğunluk ya da engel bildirdi; kısa rehber istekleri bir süre gönderilmiyor. */
class ShortEpgPausedException : Exception("Kısa rehber istekleri duraklatıldı")

/** 429/403 sonrası kısa rehber isteklerinin durduğu süre. */
internal const val SHORT_EPG_PAUSE_MS = 2L * 60_000L

internal fun shouldPauseShortEpg(httpCode: Int): Boolean = httpCode == 429 || httpCode == 403

/** Kısa rehber yanıtı. PHP panelleri programı olmayan kanalda nesne yerine `[]` ya da boş gövde gönderir: hata değildir. */
internal fun parseShortEpg(gson: Gson, body: String): List<EpgProgram> {
    val text = body.trim()
    if (text.isEmpty() || text.startsWith("[")) return emptyList()
    val response: ShortEpgResponse? = gson.fromJson(text, ShortEpgResponse::class.java)
    return response?.epgListings ?: emptyList()
}
