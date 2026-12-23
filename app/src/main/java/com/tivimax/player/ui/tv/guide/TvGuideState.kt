package com.tivimax.player.ui.tv.guide

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class TvGuideLayer { GROUPS, GRID, MENU }

/** Rehberde kumandanın istediği, ekranın dışında karşılığı olan işler. */
sealed interface TvGuideIntent {
    data object OpenRail : TvGuideIntent
    data object ReturnToPlaying : TvGuideIntent
    data class GroupFocused(val index: Int) : TvGuideIntent
    data class GroupSelected(val index: Int) : TvGuideIntent
    /** Sağ tuşu: gruptan rehbere geçiş. Kanal grubu olmayan satırı çalıştırmaz. */
    data class GroupEntered(val index: Int) : TvGuideIntent
    data class GroupMenu(val index: Int) : TvGuideIntent
    data class ProgramSelected(val row: Int, val block: GuideBlock?) : TvGuideIntent
    data class ChannelMenu(val row: Int) : TvGuideIntent
    data class MenuSelected(val index: Int) : TvGuideIntent
}

/** Kumanda işlenirken rehberin o anki verisi. */
interface TvGuideData {
    val nowSec: Long
    val rowCount: Int
    val groupCount: Int
    val menuCount: Int
    val selectedGroupIndex: Int
    val visibleRows: Int
    fun blocks(row: Int): List<GuideBlock>
    fun oldestSec(row: Int): Long
}

/**
 * TV rehberinin odak durumu: ana menü ◀ gruplar ◀ rehber.
 * Odak Compose'un komşu aramasına bırakılmaz; tek bir odak hedefi bütün tuşları buraya verir.
 */
@Stable
class TvGuideState {
    var layer by mutableStateOf(TvGuideLayer.GRID)
        private set
    var cursor by mutableStateOf(GuideCursor())
    var groupIndex by mutableIntStateOf(0)
    var menuIndex by mutableIntStateOf(0)
        private set
    private var layerBeforeMenu = TvGuideLayer.GRID

    fun showGrid() { layer = TvGuideLayer.GRID }

    fun showGroups(index: Int) {
        groupIndex = index.coerceAtLeast(0)
        layer = TvGuideLayer.GROUPS
    }

    fun openMenu() {
        if (layer != TvGuideLayer.MENU) layerBeforeMenu = layer
        menuIndex = 0
        layer = TvGuideLayer.MENU
    }

    fun closeMenu() {
        if (layer == TvGuideLayer.MENU) layer = layerBeforeMenu
    }

    /** Grup değişince ya da rehbere yeni girilince şimdiki zamana ve [row] satırına döner. */
    fun resetTo(row: Int, nowSec: Long) {
        cursor = GuideTimeline.home(nowSec, row.coerceAtLeast(0))
    }

    /** Uzun basışın ayrı anlamı var mı? Yoksa tuş basıldığı anda çalışır ve basılı tutunca tekrarlar. */
    fun hasLongPress(key: TvKey): Boolean = when (key) {
        TvKey.OK -> layer != TvGuideLayer.MENU
        TvKey.BACK -> true
        else -> false
    }

    fun onKey(key: TvKey, long: Boolean, data: TvGuideData): TvGuideIntent? = when (layer) {
        TvGuideLayer.GROUPS -> onGroupsKey(key, long, data)
        TvGuideLayer.GRID -> onGridKey(key, long, data)
        TvGuideLayer.MENU -> onMenuKey(key, data)
    }

    private fun onGroupsKey(key: TvKey, long: Boolean, data: TvGuideData): TvGuideIntent? {
        if (data.groupCount == 0 && key != TvKey.BACK && key != TvKey.LEFT) return null
        return when (key) {
            TvKey.UP -> focusGroup(groupIndex - 1, data)
            TvKey.DOWN -> focusGroup(groupIndex + 1, data)
            TvKey.PAGE_UP, TvKey.CHANNEL_UP -> focusGroup(groupIndex - data.visibleRows, data)
            TvKey.PAGE_DOWN, TvKey.CHANNEL_DOWN -> focusGroup(groupIndex + data.visibleRows, data)
            TvKey.OK -> if (long) TvGuideIntent.GroupMenu(groupIndex) else TvGuideIntent.GroupSelected(groupIndex)
            TvKey.RIGHT -> TvGuideIntent.GroupEntered(groupIndex)
            TvKey.MENU -> TvGuideIntent.GroupMenu(groupIndex)
            TvKey.LEFT -> TvGuideIntent.OpenRail
            TvKey.BACK -> if (long) TvGuideIntent.ReturnToPlaying else TvGuideIntent.OpenRail
            else -> null
        }
    }

    private fun focusGroup(index: Int, data: TvGuideData): TvGuideIntent? {
        val target = index.coerceIn(0, data.groupCount - 1)
        if (target == groupIndex) return null
        groupIndex = target
        return TvGuideIntent.GroupFocused(target)
    }

    private fun onGridKey(key: TvKey, long: Boolean, data: TvGuideData): TvGuideIntent? {
        when (key) {
            TvKey.BACK -> {
                if (long) return TvGuideIntent.ReturnToPlaying
                cursor = GuideTimeline.home(data.nowSec, cursor.row)
                showGroups(data.selectedGroupIndex)
                return null
            }
            TvKey.LEFT -> {
                val moved = if (data.rowCount == 0) null else GuideTimeline.moveLeft(
                    cursor, data.blocks(cursor.row), data.nowSec, data.oldestSec(cursor.row)
                )
                if (moved == null) {
                    cursor = GuideTimeline.home(data.nowSec, cursor.row)
                    showGroups(data.selectedGroupIndex)
                } else {
                    cursor = moved
                }
                return null
            }
            else -> Unit
        }
        if (data.rowCount == 0) return null
        when (key) {
            TvKey.UP -> cursor = GuideTimeline.moveRow(cursor, -1, data.rowCount)
            TvKey.DOWN -> cursor = GuideTimeline.moveRow(cursor, 1, data.rowCount)
            TvKey.PAGE_UP, TvKey.CHANNEL_UP -> cursor = GuideTimeline.moveRow(cursor, -data.visibleRows, data.rowCount)
            TvKey.PAGE_DOWN, TvKey.CHANNEL_DOWN -> cursor = GuideTimeline.moveRow(cursor, data.visibleRows, data.rowCount)
            TvKey.RIGHT -> cursor = GuideTimeline.moveRight(cursor, data.blocks(cursor.row), data.nowSec)
            TvKey.OK -> return if (long) TvGuideIntent.ChannelMenu(cursor.row) else TvGuideIntent.ProgramSelected(
                cursor.row, GuideTimeline.blockAt(data.blocks(cursor.row), cursor.anchorSec)
            )
            TvKey.MENU -> return TvGuideIntent.ChannelMenu(cursor.row)
            TvKey.GUIDE -> return TvGuideIntent.ReturnToPlaying
            else -> Unit
        }
        return null
    }

    private fun onMenuKey(key: TvKey, data: TvGuideData): TvGuideIntent? {
        when (key) {
            TvKey.UP -> if (data.menuCount > 0) menuIndex = (menuIndex - 1 + data.menuCount) % data.menuCount
            TvKey.DOWN -> if (data.menuCount > 0) menuIndex = (menuIndex + 1) % data.menuCount
            TvKey.OK -> if (menuIndex < data.menuCount) return TvGuideIntent.MenuSelected(menuIndex)
            TvKey.BACK, TvKey.LEFT, TvKey.MENU -> closeMenu()
            else -> Unit
        }
        return null
    }
}
