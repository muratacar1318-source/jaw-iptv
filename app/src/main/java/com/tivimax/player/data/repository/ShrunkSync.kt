package com.tivimax.player.data.repository

import kotlin.math.abs

/** Sunucu eldekinin yarısından az kayıt gönderdiğinde silme atlanır; o indirmede görülen sayı ve zamanı. */
internal data class ShrunkSync(val seenCount: Int, val atMs: Long) {
    fun encode(): String = "$seenCount:$atMs"

    companion object {
        /** İki indirme bu kadar arayla aynı sonucu verirse küçülme kalıcı sayılır. */
        const val MIN_INTERVAL_MS = 60L * 60_000L

        fun decode(text: String?): ShrunkSync? {
            val parts = text?.split(':')?.takeIf { it.size == 2 } ?: return null
            return ShrunkSync(parts[0].toIntOrNull() ?: return null, parts[1].toLongOrNull() ?: return null)
        }
    }
}

internal enum class ShrinkDecision {
    /** Yeni sayı ve zaman saklanır, silinmez. */
    REMEMBER,
    /** Aynı küçülme ama aradan yeterli süre geçmedi: ilk kayıt durur, silinmez. */
    WAIT,
    /** Küçülme doğrulandı: eski kayıtlar silinebilir. */
    CONFIRMED
}

/** Yeni liste eldekinin yarısından az mı? ([XtreamRepository.safeStaleIds] ile aynı eşik) */
internal fun isShrunk(existingCount: Int, seenCount: Int): Boolean =
    seenCount > 0 && existingCount > 0 && seenCount < existingCount / 2

internal fun shrinkDecision(previous: ShrunkSync?, seenCount: Int, nowMs: Long): ShrinkDecision = when {
    previous == null || abs(seenCount - previous.seenCount) > previous.seenCount * 0.05 -> ShrinkDecision.REMEMBER
    // Mutlak fark: cihaz saati geri alındıysa kayıt gelecekte görünür, karar kilitlenmesin
    abs(nowMs - previous.atMs) < ShrunkSync.MIN_INTERVAL_MS -> ShrinkDecision.WAIT
    else -> ShrinkDecision.CONFIRMED
}

/** Sunucuda artık olmayan ve içinde içerik kalmamış kategoriler ([categories]: kimlik → içerik sayısı). */
internal fun emptyStaleCategories(categories: List<Pair<String, Int>>, seen: Set<String>): List<String> =
    categories.filter { (id, count) -> count == 0 && id !in seen }.map { it.first }
