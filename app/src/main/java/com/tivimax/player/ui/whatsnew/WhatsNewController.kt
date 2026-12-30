package com.tivimax.player.ui.whatsnew

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.tivimax.player.data.preferences.appDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Tanıtılan en son büyük sürüm; yeni bir tanıtım yazılınca artırılır. */
internal const val WHATS_NEW_EDITION = 3

internal object WhatsNewPolicy {
    /**
     * Tanıtım yalnız eski sürümden gelene gösterilir: uygulamayı ilk kez kuranın karşılaştıracağı bir şey yoktur.
     * [seenEdition] null ise kayıt hiç yazılmamıştır (3.0 öncesi ya da yeni kurulum).
     */
    fun shouldShow(seenEdition: Int?, hadPlaylist: Boolean): Boolean =
        if (seenEdition == null) hadPlaylist else seenEdition < WHATS_NEW_EDITION
}

/** Büyük sürümden sonra bir kez açılan "Yenilikler" penceresi. */
class WhatsNewController(private val context: Context, private val scope: CoroutineScope) {
    private val key = intPreferencesKey("whats_new_seen_edition")
    private val _isPending = MutableStateFlow(false)
    val isPending: StateFlow<Boolean> = _isPending.asStateFlow()

    /** Açılışta bir kez çağrılır; [hadPlaylist]: uygulama açılırken kayıtlı liste var mıydı. */
    fun check(hadPlaylist: Boolean) {
        scope.launch {
            try {
                val seen = context.appDataStore.data.first()[key]
                if (WhatsNewPolicy.shouldShow(seen, hadPlaylist)) _isPending.value = true
                else if (seen != WHATS_NEW_EDITION) markSeen()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("WhatsNew", "Yenilikler kaydı okunamadı (${e.javaClass.simpleName})")
            }
        }
    }

    fun dismiss() {
        _isPending.value = false
        scope.launch {
            try {
                markSeen()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("WhatsNew", "Yenilikler kaydı yazılamadı (${e.javaClass.simpleName})")
            }
        }
    }

    private suspend fun markSeen() {
        context.appDataStore.edit { it[key] = WHATS_NEW_EDITION }
    }
}
