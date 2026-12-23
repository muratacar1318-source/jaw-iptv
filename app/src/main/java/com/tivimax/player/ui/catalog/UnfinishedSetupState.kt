package com.tivimax.player.ui.catalog

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.tivimax.player.data.playlist.Playlist
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.design.JawEmptyState

/** Liste açıldı ama bütün adımlar hiç bitmedi: son güncelleme zamanı ancak kurulum tamamlanınca yazılır. */
internal fun isSetupUnfinished(playlist: Playlist?): Boolean =
    playlist != null && playlist.isSynced && playlist.lastSyncAt.isBlank()

/** Kurulum yarıda bırakıldığı için boş kalan Filmler/Diziler ekranı. [contentName]: "Filmler" ya da "Diziler". */
@Composable
internal fun UnfinishedSetupState(viewModel: MainViewModel, contentName: String) {
    val syncState by viewModel.playlistSyncState.collectAsState()
    val canResume by viewModel.canResumePlaylistUpdate.collectAsState()
    if (syncState.isSyncing) {
        JawEmptyState(
            icon = Icons.Default.CloudDownload,
            title = "$contentName hazırlanıyor",
            message = "İndirme bitince burada görünür."
        )
    } else {
        JawEmptyState(
            icon = Icons.Default.CloudDownload,
            title = "$contentName henüz indirilmedi",
            message = "Kurulum yarım kaldı.",
            actionLabel = "İçerikleri indir",
            onAction = {
                if (canResume) viewModel.resumePlaylistUpdate() else viewModel.refreshPlaylistContent()
            }
        )
    }
}
