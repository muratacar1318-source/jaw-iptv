package com.tivimax.player.player

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Altyazıyı çizen ve istenirse geciktiren denetleyici.
 *
 * PlayerView'in dahili SubtitleView'i gizlenir, yerine özel bir SubtitleView konur; böylece altyazı
 * her türde aynı yükseklikte durur ([SubtitlePlacement]).
 * subtitleDelayMs == 0 iken: yazılar geldiği anda gösterilir.
 * subtitleDelayMs > 0 iken: cue grupları player.currentPosition >= (cue pozisyonu + gecikme) kuralına
 * göre ~40ms aralıklarla oynatıcı pozisyonuna göre gecikmeli gösterilir.
 */
@OptIn(UnstableApi::class)
class DelayedSubtitleController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private data class CueEntry(
        val positionMs: Long,
        val cueGroup: CueGroup
    )

    private var targetPlayer: Player? = null
    private var targetPlayerView: PlayerView? = null
    private var customSubtitleView: SubtitleView? = null

    private var subtitleDelayMs: Long = 0L
    private var subtitleColor: String = "BEYAZ"
    private var subtitleSize: String = "ORTA"
    private var appliedStyleColor: String? = null
    private var appliedStyleSize: String? = null
    private var appliedStyleTargetView: PlayerView? = null

    private val cueQueue = ArrayList<CueEntry>()
    private var lastRenderedCueGroup: CueGroup? = null
    private var tickerJob: Job? = null
    private var appliedBottomPadding = -1f

    private val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyBottomPadding() }

    private val playerListener = object : Player.Listener {
        override fun onCues(cueGroup: CueGroup) {
            if (subtitleDelayMs <= 0L) {
                showCues(cueGroup)
                return
            }
            val player = targetPlayer ?: return
            val currentPos = player.currentPosition
            synchronized(cueQueue) {
                cueQueue.add(CueEntry(currentPos, cueGroup))
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            clearQueueAndCues()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            clearQueueAndCues()
        }

        override fun onTracksChanged(tracks: Tracks) {
            var hasSelectedSub = false
            for (group in tracks.groups) {
                if (group.type == C.TRACK_TYPE_TEXT && group.isSelected) {
                    hasSelectedSub = true
                    break
                }
            }
            if (!hasSelectedSub) {
                clearQueueAndCues()
            }
        }
    }

    fun attach(playerView: PlayerView, player: Player) {
        if (targetPlayer === player && targetPlayerView === playerView) {
            if (appliedStyleColor != subtitleColor || appliedStyleSize != subtitleSize || appliedStyleTargetView !== playerView) {
                applyStyling()
            }
            if (subtitleDelayMs > 0L && tickerJob?.isActive != true) {
                startTicker()
            } else if (subtitleDelayMs <= 0L) {
                stopTicker()
            }
            return
        }

        detach()

        targetPlayer = player
        targetPlayerView = playerView

        var subView = playerView.findViewWithTag<SubtitleView>(TAG_CUSTOM_SUBTITLE)
        if (subView == null) {
            subView = SubtitleView(context).apply {
                tag = TAG_CUSTOM_SUBTITLE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            // Dahili altyazıyla aynı yere, görüntü çerçevesinin içine konur
            (playerView.subtitleView?.parent as? ViewGroup ?: playerView).addView(subView)
        }
        subView.addOnLayoutChangeListener(layoutListener)
        customSubtitleView = subView
        playerView.subtitleView?.visibility = View.GONE

        applyStyling()
        if (subtitleDelayMs <= 0L) showCues(player.currentCues)

        player.addListener(playerListener)
        if (subtitleDelayMs > 0L) {
            startTicker()
        } else {
            stopTicker()
        }
    }

    fun updateDelay(delayMs: Long) {
        val clamped = delayMs.coerceIn(0L, 5000L)
        if (subtitleDelayMs == clamped) return
        val wasZero = subtitleDelayMs == 0L
        subtitleDelayMs = clamped

        if (clamped == 0L) {
            stopTicker()
            clearQueueAndCues()
        } else {
            if (wasZero) {
                // Gecikme açıldığında mevcut pozisyonu sıfırdan takip et
                clearQueueAndCues()
            }
            if (targetPlayer != null && tickerJob?.isActive != true) {
                startTicker()
            }
        }
    }

    fun updateStyle(color: String, size: String) {
        if (subtitleColor == color &&
            subtitleSize == size &&
            appliedStyleColor == color &&
            appliedStyleSize == size &&
            appliedStyleTargetView === targetPlayerView
        ) {
            return
        }
        subtitleColor = color
        subtitleSize = size
        applyStyling()
    }

    fun clearQueueAndCues() {
        synchronized(cueQueue) {
            cueQueue.clear()
        }
        lastRenderedCueGroup = null
        val currentCues = if (subtitleDelayMs <= 0L) targetPlayer?.currentCues else null
        if (currentCues != null) showCues(currentCues) else customSubtitleView?.setCues(emptyList())
    }

    private fun showCues(cueGroup: CueGroup) {
        applyBottomPadding()
        customSubtitleView?.setCues(SubtitlePlacement.liftBottomCues(cueGroup.cues))
    }

    private fun applyBottomPadding() {
        val subView = customSubtitleView ?: return
        val playerView = targetPlayerView ?: return
        val padding = SubtitlePlacement.bottomPadding(subView.height, playerView.height, playerView.scaleY)
        if (padding == appliedBottomPadding) return
        appliedBottomPadding = padding
        subView.setBottomPaddingFraction(padding)
    }

    fun detach() {
        stopTicker()

        targetPlayer?.removeListener(playerListener)
        targetPlayer = null

        clearQueueAndCues()

        targetPlayerView?.subtitleView?.visibility = View.VISIBLE
        customSubtitleView?.let {
            it.removeOnLayoutChangeListener(layoutListener)
            (it.parent as? ViewGroup)?.removeView(it)
        }
        appliedBottomPadding = -1f
        customSubtitleView = null
        targetPlayerView = null
        appliedStyleColor = null
        appliedStyleSize = null
        appliedStyleTargetView = null
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun startTicker() {
        if (subtitleDelayMs <= 0L) {
            stopTicker()
            return
        }
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && subtitleDelayMs > 0L) {
                delay(40L)
                updateDelayedCues()
            }
        }
    }

    private fun updateDelayedCues() {
        val player = targetPlayer ?: return
        val subView = customSubtitleView ?: return
        val delayMs = subtitleDelayMs

        if (delayMs <= 0L) return

        val currentPos = player.currentPosition

        synchronized(cueQueue) {
            if (cueQueue.isEmpty()) return

            // Geriye doğru atlama veya seek tespit edildiğinde kuyruğu sıfırla
            if (currentPos < cueQueue.first().positionMs - 500L) {
                cueQueue.clear()
                lastRenderedCueGroup = null
                subView.setCues(emptyList())
                return
            }

            var latestEligibleIndex = -1
            for (i in 0 until cueQueue.size) {
                val entry = cueQueue[i]
                if (currentPos >= entry.positionMs + delayMs) {
                    latestEligibleIndex = i
                } else {
                    break
                }
            }

            if (latestEligibleIndex >= 0) {
                val eligibleEntry = cueQueue[latestEligibleIndex]
                if (lastRenderedCueGroup !== eligibleEntry.cueGroup) {
                    showCues(eligibleEntry.cueGroup)
                    lastRenderedCueGroup = eligibleEntry.cueGroup
                }

                if (latestEligibleIndex > 0) {
                    cueQueue.subList(0, latestEligibleIndex).clear()
                }
            }
        }
    }

    private fun applyStyling() {
        val subTextColor = when (subtitleColor) {
            "SARI" -> android.graphics.Color.rgb(255, 215, 0)
            "YESIL" -> android.graphics.Color.rgb(0, 230, 118)
            "MAVI" -> android.graphics.Color.rgb(64, 196, 255)
            else -> android.graphics.Color.WHITE
        }
        val subTextSp = SubtitlePlacement.textSp(subtitleSize)
        val style = CaptionStyleCompat(
            subTextColor,
            android.graphics.Color.argb(160, 0, 0, 0),
            android.graphics.Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
            android.graphics.Color.BLACK,
            null
        )

        customSubtitleView?.let {
            it.setStyle(style)
            it.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subTextSp)
        }
        applyBottomPadding()

        appliedStyleColor = subtitleColor
        appliedStyleSize = subtitleSize
        appliedStyleTargetView = targetPlayerView
    }

    companion object {
        private const val TAG_CUSTOM_SUBTITLE = "delayed_subtitle_view"
    }
}
