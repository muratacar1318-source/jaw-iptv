package com.tivimax.player.ui.tv.guide

/** Rehberdeki bir programın ham hâli (saniye cinsinden zaman damgalarıyla). */
data class GuideProgram(
    val startSec: Long,
    val endSec: Long,
    val title: String,
    val description: String = "",
    val hasArchive: Boolean = false,
    val hasReminder: Boolean = false,
    /** Sunucu yalnız program adını verdiyse saatleri gösterilmez. */
    val isTimeKnown: Boolean = true
)

/** Zaman çizelgesindeki bir kutucuk. [program] boşsa o aralık için bilgi yoktur. */
data class GuideBlock(
    val startSec: Long,
    val endSec: Long,
    val program: GuideProgram?
) {
    fun contains(sec: Long): Boolean = sec in startSec until endSec
}

/** Rehber imleci: satır, satırlar arasında korunan zaman noktası ve görünen pencerenin başı. */
data class GuideCursor(
    val row: Int = 0,
    val anchorSec: Long = 0L,
    val windowStartSec: Long = 0L
)

/** Rehber ızgarasında program kutucuklarını dizen ve kumandayla gezinmeyi hesaplayan saf mantık. */
object GuideTimeline {
    const val SLOT_SEC = 1800L
    const val WINDOW_SEC = 2 * 3600L
    /** Bellekte 24 saatlik program tutulur (`EpgCache.AHEAD_MS`); rehber bilginin bittiği yerde durur. */
    const val FUTURE_LIMIT_SEC = 24 * 3600L

    /** Kutucuğun başlığı okunabilsin diye ekranda kalması gereken en az süre. */
    private const val MIN_VISIBLE_SEC = 900L

    fun floorSlot(sec: Long): Long = Math.floorDiv(sec, SLOT_SEC) * SLOT_SEC

    fun home(nowSec: Long, row: Int = 0): GuideCursor =
        GuideCursor(row = row, anchorSec = nowSec, windowStartSec = floorSlot(nowSec))

    /** [fromSec]–[toSec] aralığını boşluksuz ve çakışmasız kutucuklarla doldurur. */
    fun blocks(programs: List<GuideProgram>, fromSec: Long, toSec: Long): List<GuideBlock> {
        val result = ArrayList<GuideBlock>()
        var cursor = fromSec
        programs.asSequence()
            .filter { it.endSec > it.startSec && it.endSec > fromSec && it.startSec < toSec }
            .sortedBy { it.startSec }
            .forEach { program ->
                if (program.endSec <= cursor && result.isNotEmpty()) return@forEach
                val start = if (result.isEmpty()) program.startSec else maxOf(program.startSec, cursor)
                if (start > cursor) result.add(GuideBlock(cursor, start, null))
                result.add(GuideBlock(start, program.endSec, program))
                cursor = program.endSec
            }
        if (cursor < toSec) result.add(GuideBlock(cursor, toSec, null))
        return result
    }

    fun indexAt(blocks: List<GuideBlock>, sec: Long): Int {
        if (blocks.isEmpty()) return -1
        val index = blocks.indexOfFirst { it.contains(sec) }
        if (index >= 0) return index
        return if (sec < blocks.first().startSec) 0 else blocks.lastIndex
    }

    fun blockAt(blocks: List<GuideBlock>, sec: Long): GuideBlock? = blocks.getOrNull(indexAt(blocks, sec))

    fun moveRow(cursor: GuideCursor, delta: Int, rowCount: Int): GuideCursor {
        if (rowCount <= 0) return cursor
        return cursor.copy(row = (cursor.row + delta).coerceIn(0, rowCount - 1))
    }

    /** Sağ: sonraki program. Ekrana sığmayan uzun programda önce zaman birer saat kayar. */
    fun moveRight(cursor: GuideCursor, blocks: List<GuideBlock>, nowSec: Long): GuideCursor {
        val index = indexAt(blocks, cursor.anchorSec)
        if (index < 0) return cursor
        val block = blocks[index]
        val maxWindowStart = floorSlot(nowSec + FUTURE_LIMIT_SEC) - WINDOW_SEC
        if (block.endSec > cursor.windowStartSec + WINDOW_SEC + 2 * SLOT_SEC) {
            val window = minOf(cursor.windowStartSec + 2 * SLOT_SEC, maxWindowStart)
            if (window <= cursor.windowStartSec) return cursor
            return cursor.copy(windowStartSec = window, anchorSec = maxOf(cursor.anchorSec, window))
        }
        val next = blocks.getOrNull(index + 1) ?: return cursor
        if (next.contains(nowSec)) return home(nowSec, cursor.row)
        if (next.startSec >= maxWindowStart + WINDOW_SEC) return cursor
        return moveInto(cursor, next, maxWindowStart)
    }

    private fun moveInto(cursor: GuideCursor, block: GuideBlock, maxWindowStart: Long): GuideCursor {
        val windowEnd = cursor.windowStartSec + WINDOW_SEC
        val visible = minOf(block.endSec, windowEnd) - block.startSec
        val needed = minOf(MIN_VISIBLE_SEC, block.endSec - block.startSec)
        val window = if (visible >= needed) cursor.windowStartSec
        else minOf(floorSlot(block.startSec) - SLOT_SEC, maxWindowStart).coerceAtLeast(cursor.windowStartSec)
        return cursor.copy(anchorSec = maxOf(block.startSec, window), windowStartSec = window)
    }

    /**
     * Sol: önceki program. Yayındaki programdan sola gidince (kanalın arşivi yoksa) `null` döner;
     * çağıran taraf grupları açar. Arşivli kanalda [oldestSec] zamanına kadar geri gidilir.
     */
    fun moveLeft(cursor: GuideCursor, blocks: List<GuideBlock>, nowSec: Long, oldestSec: Long): GuideCursor? {
        val index = indexAt(blocks, cursor.anchorSec)
        if (index < 0) return null
        val block = blocks[index]
        val homeWindow = floorSlot(nowSec)
        if (block.startSec < cursor.windowStartSec && cursor.windowStartSec > homeWindow) {
            val window = maxOf(cursor.windowStartSec - 2 * SLOT_SEC, homeWindow)
            return cursor.copy(windowStartSec = window, anchorSec = maxOf(block.startSec, window, if (block.contains(nowSec)) nowSec else 0L))
        }
        val previous = blocks.getOrNull(index - 1)
        if (previous == null || (previous.endSec <= nowSec && previous.program?.hasArchive != true)) {
            // Arada bilgi yoksa ondan önceki arşivli programa atlanır
            blocks.subList(0, index).lastOrNull { it.program?.hasArchive == true && it.startSec >= oldestSec }?.let {
                return cursor.copy(anchorSec = it.startSec, windowStartSec = minOf(cursor.windowStartSec, floorSlot(it.startSec)))
            }
            // Zaten geçmişteyse gruplara atlamadan bir saat daha geri kayılır; o aralık bu sırada yüklenir
            val window = maxOf(cursor.windowStartSec - 2 * SLOT_SEC, floorSlot(oldestSec))
            return if (block.endSec <= nowSec && window < cursor.windowStartSec) {
                cursor.copy(anchorSec = window, windowStartSec = window)
            } else null
        }
        if (previous.endSec <= nowSec && previous.startSec < oldestSec) return null
        if (previous.contains(nowSec)) return home(nowSec, cursor.row)
        val window = minOf(cursor.windowStartSec, floorSlot(previous.startSec))
        return cursor.copy(anchorSec = previous.startSec, windowStartSec = window)
    }

    /** Programın [nowSec] anındaki ilerlemesi; yayında değilse `null`. */
    fun progress(block: GuideBlock, nowSec: Long): Float? =
        if (block.program != null && block.contains(nowSec)) {
            ((nowSec - block.startSec).toFloat() / (block.endSec - block.startSec)).coerceIn(0f, 1f)
        } else null

    fun remainingText(endSec: Long, nowSec: Long): String {
        val minutes = (endSec - nowSec + 59) / 60
        return when {
            minutes <= 0 -> ""
            minutes < 60 -> "$minutes dk kaldı"
            minutes % 60 == 0L -> "${minutes / 60} sa kaldı"
            else -> "${minutes / 60} sa ${minutes % 60} dk kaldı"
        }
    }
}
