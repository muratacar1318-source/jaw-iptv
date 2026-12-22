package com.tivimax.player.ui.tv.guide

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class TvPlayerLayer { NONE, INFO, QUICK_MENU, CHANNELS, GROUPS, PROGRAM_INFO, OPTIONS }

sealed interface TvPlayerIntent {
    data object ChannelUp : TvPlayerIntent
    data object ChannelDown : TvPlayerIntent
    data object PreviousChannel : TvPlayerIntent
    data object OpenGuide : TvPlayerIntent
    data object OpenSearch : TvPlayerIntent
    data object ChannelsOpened : TvPlayerIntent
    /** Kumanda ayarından tuşa atanan, panel durumunu değiştirmeyen iş. */
    data class RunAction(val action: TvRemoteAction) : TvPlayerIntent
    data class CardSelected(val index: Int) : TvPlayerIntent
    data class QuickSelected(val index: Int) : TvPlayerIntent
    data class ChannelSelected(val index: Int) : TvPlayerIntent
    data class ChannelMenu(val index: Int) : TvPlayerIntent
    data class ProgramSelected(val index: Int) : TvPlayerIntent
    data class GroupSelected(val index: Int) : TvPlayerIntent
    data class OptionSelected(val index: Int) : TvPlayerIntent
}

/** Kumanda işlenirken panellerdeki öğe sayıları ve konumlar. */
data class TvPlayerCounts(
    val cards: Int = 0,
    val quickItems: Int = 0,
    val channels: Int = 0,
    val playingChannelIndex: Int = 0,
    val programs: Int = 0,
    val currentProgramIndex: Int = 0,
    val groups: Int = 0,
    val selectedGroupIndex: Int = 0,
    val options: Int = 0,
    val pageSize: Int = 8
)

/**
 * Tam ekran oynatıcının panel ve kumanda durumu.
 * Panel yokken OK bilgi, Menü hızlı menü, Geri rehber açar; yön tuşlarının, uzun OK'un ve renkli
 * tuşların işi [remote] düzeninden gelir (varsayılanı bkz. [TvRemoteSlot]).
 */
@Stable
class TvPlayerPanelState {
    var remote by mutableStateOf(TvRemoteMap())
    var layer by mutableStateOf(TvPlayerLayer.NONE)
        private set
    /** Bilgi panelinde odak kartlarda mı (0), seçenek simgelerinde mi (1)? */
    var infoRow by mutableIntStateOf(0)
        private set
    var cardIndex by mutableIntStateOf(0)
        private set
    var quickIndex by mutableIntStateOf(0)
        private set
    var channelIndex by mutableIntStateOf(0)
    /** Kanal listesinde odak: 0 kanallar, 1 seçili kanalın programları. */
    var channelColumn by mutableIntStateOf(0)
        private set
    var programIndex by mutableIntStateOf(0)
    var groupIndex by mutableIntStateOf(0)
        private set
    var optionIndex by mutableIntStateOf(0)
        private set
    private var layerBeforeOptions = TvPlayerLayer.NONE

    fun close() { layer = TvPlayerLayer.NONE }

    fun showInfo() {
        infoRow = 0
        cardIndex = 0
        quickIndex = 0
        layer = TvPlayerLayer.INFO
    }

    fun showQuickMenu() {
        quickIndex = 0
        layer = TvPlayerLayer.QUICK_MENU
    }

    fun showProgramInfo() { layer = TvPlayerLayer.PROGRAM_INFO }

    fun showChannels(index: Int) {
        channelIndex = index.coerceAtLeast(0)
        channelColumn = 0
        layer = TvPlayerLayer.CHANNELS
    }

    /** Alt seçenek listesini açar; Geri ile açıldığı panele dönülür. */
    fun showOptions(selectedIndex: Int = 0) {
        if (layer != TvPlayerLayer.OPTIONS) layerBeforeOptions = layer
        optionIndex = selectedIndex.coerceAtLeast(0)
        layer = TvPlayerLayer.OPTIONS
    }

    fun closeOptions() {
        if (layer == TvPlayerLayer.OPTIONS) layer = layerBeforeOptions
    }

    fun hasLongPress(key: TvKey): Boolean = when (layer) {
        TvPlayerLayer.NONE -> remote.action(key, isLong = true) != TvRemoteAction.NONE
        TvPlayerLayer.CHANNELS -> key == TvKey.OK
        else -> false
    }

    /** Panel yokken basılı tutulan yön tuşu yalnız kanal geziyorsa tekrarlar. */
    fun canRepeat(key: TvKey): Boolean =
        layer != TvPlayerLayer.NONE || key !in DirectionKeys || remote.action(key, isLong = false).canRepeat

    fun onKey(key: TvKey, long: Boolean, counts: TvPlayerCounts): TvPlayerIntent? {
        when (key) {
            TvKey.CHANNEL_UP -> if (layer != TvPlayerLayer.CHANNELS && layer != TvPlayerLayer.GROUPS) return TvPlayerIntent.ChannelUp
            TvKey.CHANNEL_DOWN -> if (layer != TvPlayerLayer.CHANNELS && layer != TvPlayerLayer.GROUPS) return TvPlayerIntent.ChannelDown
            TvKey.LAST_CHANNEL -> return TvPlayerIntent.PreviousChannel
            TvKey.GUIDE -> return TvPlayerIntent.OpenGuide
            in TvColorKeys -> return if (layer in ListLayers) null else runRemote(remote.action(key, isLong = false), counts)
            else -> Unit
        }
        return when (layer) {
            TvPlayerLayer.NONE -> onPlainKey(key, long, counts)
            TvPlayerLayer.INFO -> onInfoKey(key, counts)
            TvPlayerLayer.QUICK_MENU -> onQuickKey(key, counts)
            TvPlayerLayer.CHANNELS -> onChannelsKey(key, long, counts)
            TvPlayerLayer.GROUPS -> onGroupsKey(key, counts)
            TvPlayerLayer.PROGRAM_INFO -> {
                if (key == TvKey.BACK || key == TvKey.OK || key == TvKey.LEFT || key == TvKey.INFO) close()
                null
            }
            TvPlayerLayer.OPTIONS -> onOptionsKey(key, counts)
        }
    }

    private fun onPlainKey(key: TvKey, long: Boolean, counts: TvPlayerCounts): TvPlayerIntent? {
        when (key) {
            TvKey.OK -> if (long) return runRemote(remote.action(key, isLong = true), counts) else showInfo()
            TvKey.MENU -> showQuickMenu()
            TvKey.INFO -> showInfo()
            TvKey.PAGE_UP -> return TvPlayerIntent.ChannelUp
            TvKey.PAGE_DOWN -> return TvPlayerIntent.ChannelDown
            TvKey.BACK -> return TvPlayerIntent.OpenGuide
            in DirectionKeys -> return runRemote(remote.action(key, long), counts)
            else -> Unit
        }
        return null
    }

    private fun runRemote(action: TvRemoteAction, counts: TvPlayerCounts): TvPlayerIntent? {
        when (action) {
            TvRemoteAction.NONE -> Unit
            TvRemoteAction.NEXT_CHANNEL -> return TvPlayerIntent.ChannelUp
            TvRemoteAction.PREVIOUS_CHANNEL -> return TvPlayerIntent.ChannelDown
            TvRemoteAction.LAST_CHANNEL -> return TvPlayerIntent.PreviousChannel
            TvRemoteAction.GUIDE -> return TvPlayerIntent.OpenGuide
            TvRemoteAction.SEARCH -> return TvPlayerIntent.OpenSearch
            TvRemoteAction.INFO -> showInfo()
            TvRemoteAction.QUICK_MENU -> showQuickMenu()
            TvRemoteAction.PROGRAM_INFO -> showProgramInfo()
            TvRemoteAction.CHANNEL_LIST -> {
                showChannels(counts.playingChannelIndex)
                return TvPlayerIntent.ChannelsOpened
            }
            TvRemoteAction.PLAY_PAUSE, TvRemoteAction.AUDIO, TvRemoteAction.SUBTITLE,
            TvRemoteAction.ASPECT, TvRemoteAction.FAVORITE, TvRemoteAction.SLEEP -> return TvPlayerIntent.RunAction(action)
        }
        return null
    }

    private fun onInfoKey(key: TvKey, counts: TvPlayerCounts): TvPlayerIntent? {
        when (key) {
            TvKey.LEFT -> if (infoRow == 0) cardIndex = step(cardIndex, -1, counts.cards) else quickIndex = step(quickIndex, -1, counts.quickItems)
            TvKey.RIGHT -> if (infoRow == 0) cardIndex = step(cardIndex, 1, counts.cards) else quickIndex = step(quickIndex, 1, counts.quickItems)
            TvKey.DOWN -> if (infoRow == 0 && counts.quickItems > 0) infoRow = 1
            TvKey.UP -> if (infoRow == 1) infoRow = 0 else close()
            TvKey.OK -> return if (infoRow == 0) TvPlayerIntent.CardSelected(cardIndex) else TvPlayerIntent.QuickSelected(quickIndex)
            TvKey.MENU -> showQuickMenu()
            TvKey.BACK, TvKey.INFO -> close()
            else -> Unit
        }
        return null
    }

    private fun onQuickKey(key: TvKey, counts: TvPlayerCounts): TvPlayerIntent? {
        when (key) {
            TvKey.LEFT -> quickIndex = step(quickIndex, -1, counts.quickItems)
            TvKey.RIGHT -> quickIndex = step(quickIndex, 1, counts.quickItems)
            TvKey.OK -> return TvPlayerIntent.QuickSelected(quickIndex)
            TvKey.BACK, TvKey.MENU, TvKey.UP, TvKey.DOWN -> close()
            TvKey.INFO -> showInfo()
            else -> Unit
        }
        return null
    }

    private fun onChannelsKey(key: TvKey, long: Boolean, counts: TvPlayerCounts): TvPlayerIntent? {
        val inPrograms = channelColumn == 1
        when (key) {
            TvKey.UP -> if (inPrograms) programIndex = step(programIndex, -1, counts.programs) else channelIndex = step(channelIndex, -1, counts.channels)
            TvKey.DOWN -> if (inPrograms) programIndex = step(programIndex, 1, counts.programs) else channelIndex = step(channelIndex, 1, counts.channels)
            TvKey.CHANNEL_UP, TvKey.PAGE_UP -> if (!inPrograms) channelIndex = step(channelIndex, -counts.pageSize, counts.channels)
            TvKey.CHANNEL_DOWN, TvKey.PAGE_DOWN -> if (!inPrograms) channelIndex = step(channelIndex, counts.pageSize, counts.channels)
            TvKey.LEFT -> if (inPrograms) channelColumn = 0 else {
                groupIndex = counts.selectedGroupIndex.coerceAtLeast(0)
                layer = TvPlayerLayer.GROUPS
            }
            TvKey.RIGHT -> if (!inPrograms && counts.programs > 0) {
                programIndex = counts.currentProgramIndex.coerceIn(0, counts.programs - 1)
                channelColumn = 1
            }
            TvKey.OK -> if (inPrograms) {
                if (!long) return TvPlayerIntent.ProgramSelected(programIndex)
            } else if (counts.channels > 0) {
                return if (long) TvPlayerIntent.ChannelMenu(channelIndex) else TvPlayerIntent.ChannelSelected(channelIndex)
            }
            TvKey.MENU -> if (!inPrograms && counts.channels > 0) return TvPlayerIntent.ChannelMenu(channelIndex)
            TvKey.BACK -> close()
            else -> Unit
        }
        return null
    }

    private fun onGroupsKey(key: TvKey, counts: TvPlayerCounts): TvPlayerIntent? {
        when (key) {
            TvKey.UP -> groupIndex = step(groupIndex, -1, counts.groups)
            TvKey.DOWN -> groupIndex = step(groupIndex, 1, counts.groups)
            TvKey.CHANNEL_UP, TvKey.PAGE_UP -> groupIndex = step(groupIndex, -counts.pageSize, counts.groups)
            TvKey.CHANNEL_DOWN, TvKey.PAGE_DOWN -> groupIndex = step(groupIndex, counts.pageSize, counts.groups)
            TvKey.OK, TvKey.RIGHT -> if (counts.groups > 0) return TvPlayerIntent.GroupSelected(groupIndex)
            TvKey.BACK -> layer = TvPlayerLayer.CHANNELS
            else -> Unit
        }
        return null
    }

    private fun onOptionsKey(key: TvKey, counts: TvPlayerCounts): TvPlayerIntent? {
        when (key) {
            TvKey.UP -> if (counts.options > 0) optionIndex = (optionIndex - 1 + counts.options) % counts.options
            TvKey.DOWN -> if (counts.options > 0) optionIndex = (optionIndex + 1) % counts.options
            TvKey.OK -> if (optionIndex < counts.options) return TvPlayerIntent.OptionSelected(optionIndex)
            TvKey.BACK, TvKey.LEFT, TvKey.MENU -> closeOptions()
            else -> Unit
        }
        return null
    }

    private fun step(index: Int, delta: Int, count: Int): Int =
        if (count <= 0) 0 else (index + delta).coerceIn(0, count - 1)

    private companion object {
        val DirectionKeys = setOf(TvKey.UP, TvKey.DOWN, TvKey.LEFT, TvKey.RIGHT)
        val ListLayers = setOf(TvPlayerLayer.CHANNELS, TvPlayerLayer.GROUPS, TvPlayerLayer.OPTIONS)
    }
}
