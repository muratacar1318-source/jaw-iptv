package com.tivimax.player.data.backup

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tivimax.player.BuildConfig
import com.tivimax.player.data.preferences.appDataStore
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Listeleri, profilleri, kişisel kayıtları ve ayarları tek metne yazar ve geri yükler. */
class BackupManager(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.appDataStore)

    suspend fun export(): String = withContext(Dispatchers.Default) {
        val values = dataStore.data.first().toValues().filter { (name, value) -> BackupKeys.ruleFor(name, value) != null }
        BackupCodec.encode(values, BuildConfig.VERSION_NAME, System.currentTimeMillis())
    }

    /** Hiçbir şey yazmadan yedekte ne olduğunu söyler. */
    suspend fun preview(text: String): Result<BackupSummary> = attempt("Yedek okunamadı") {
        merge(dataStore.data.first(), BackupCodec.decode(text)).summary
    }

    /**
     * Yedeği cihazdakilerle birleştirir; tek işlemde yazılır, yarım kalmaz.
     * Başarısız sonuç her zaman kullanıcıya gösterilebilir [BackupException] taşır.
     */
    suspend fun import(text: String): Result<BackupSummary> = attempt("Yedek geri yüklenemedi") {
        val backup = BackupCodec.decode(text)
        lateinit var summary: BackupSummary
        dataStore.edit { prefs ->
            val plan = merge(prefs, backup)
            plan.changes.forEach { (name, value) -> prefs.put(name, value) }
            summary = plan.summary
        }
        summary
    }

    private fun merge(prefs: Preferences, backup: BackupCodec.Backup): BackupMerge.Plan =
        BackupMerge(prefs.toValues(), backup, System.currentTimeMillis()) { UUID.randomUUID().toString() }.plan()

    private suspend fun attempt(failure: String, block: suspend () -> BackupSummary): Result<BackupSummary> =
        withContext(Dispatchers.Default) {
            try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                Result.failure(e)
            } catch (e: Exception) {
                logFailure(failure, e)
                Result.failure(BackupException("$failure. Tekrar dene."))
            }
        }

    private fun Preferences.toValues(): Map<String, Any> = asMap().entries.associate { it.key.name to it.value }

    @Suppress("UNCHECKED_CAST")
    private fun MutablePreferences.put(name: String, value: Any) {
        when (value) {
            is String -> this[stringPreferencesKey(name)] = value
            is Int -> this[intPreferencesKey(name)] = value
            is Long -> this[longPreferencesKey(name)] = value
            is Boolean -> this[booleanPreferencesKey(name)] = value
            is Set<*> -> this[stringSetPreferencesKey(name)] = value as Set<String>
        }
    }
}

/** Günlükte yalnız hata türü yazılır; yedekte hesap bilgileri var. */
private fun logFailure(what: String, e: Throwable) {
    try {
        Log.w("BackupManager", "$what (${e.javaClass.simpleName})")
    } catch (_: Throwable) {
        // sessiz: JVM birim test ortamında Android Log yok
    }
}
