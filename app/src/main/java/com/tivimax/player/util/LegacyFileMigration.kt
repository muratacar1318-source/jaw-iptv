package com.tivimax.player.util

import android.content.Context
import android.util.Log
import com.tivimax.player.data.playlist.PlaylistRepository
import java.io.File

/**
 * Uygulamanın adı değişince eski adla kaydedilmiş dosyaları yeni ada taşır.
 * Veritabanları (ve -wal/-shm/-journal eşleri) ile hızlı önbellek tercih dosyası taşınır.
 * Hiçbir dosya açılmadan, Application.onCreate başında bir kez çalışır; yeni adlı dosya
 * zaten varsa eskisine dokunmaz.
 */
object LegacyFileMigration {

    private const val TAG = "JawIPTV"

    fun run(context: Context) {
        try {
            val dbDir = context.getDatabasePath(PlaylistRepository.DEFAULT_DB_NAME).parentFile
            renamePrefixed(dbDir)
            renamePrefixed(File(context.applicationInfo.dataDir, "shared_prefs"))
        } catch (e: Exception) {
            Log.w(TAG, "Eski kayıt dosyaları yeni ada taşınamadı", e)
        }
    }

    private fun renamePrefixed(dir: File?) {
        val files = dir?.listFiles() ?: return
        for (old in files) {
            if (!old.name.startsWith(PlaylistRepository.LEGACY_FILE_PREFIX)) continue
            val target = File(dir, PlaylistRepository.migrateLegacyDbName(old.name))
            if (target.exists()) continue
            if (!old.renameTo(target)) {
                Log.w(TAG, "Dosya taşınamadı: ${old.name}")
            }
        }
    }
}
