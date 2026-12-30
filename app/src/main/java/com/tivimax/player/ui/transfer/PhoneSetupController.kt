package com.tivimax.player.ui.transfer

import android.util.Log
import com.tivimax.player.data.transfer.LocalSetupServer
import com.tivimax.player.data.transfer.SetupAction
import com.tivimax.player.data.transfer.SetupAddress
import com.tivimax.player.data.transfer.SetupReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

enum class PhoneSetupStatus { PREPARING, NO_NETWORK, WAITING, WORKING, FAILED, DONE }

data class PhoneSetupState(
    val status: PhoneSetupStatus = PhoneSetupStatus.PREPARING,
    /** Karekodun içeriği. */
    val url: String? = null,
    /** Elle yazılacak adres. */
    val address: String? = null,
    /** Sonuç ya da hata; kullanıcıya olduğu gibi gösterilir. */
    val message: String? = null
)

/**
 * Telefondan kurulum: ekran açıkken yerel sunucuyu çalıştırır, gelen bilgileri uygulamaya iletir.
 * Geri çağrılardaki Result metinleri (hata iletisi dahil) kullanıcıya gösterilebilir Türkçe metindir.
 */
class PhoneSetupController(
    private val scope: CoroutineScope,
    private val onAddAccount: suspend (name: String, server: String, user: String, pass: String) -> Result<String>,
    private val onAddM3u: suspend (name: String, url: String, epg: String) -> Result<String>,
    private val exportBackup: suspend () -> String,
    private val importBackup: suspend (String) -> Result<String>
) {
    private val _state = MutableStateFlow(PhoneSetupState())
    val state: StateFlow<PhoneSetupState> = _state.asStateFlow()

    private var startJob: Job? = null

    @Volatile
    private var server: LocalSetupServer? = null

    // Ekran kapanıp açılsa da süren işlem bitmeden ikincisi başlamaz
    private val isBusy = AtomicBoolean(false)

    /** Ana iş parçacığında çağrılır. Ağ yoksa gelene kadar bekler. */
    fun start(canExport: Boolean = true) {
        if (startJob != null) return
        _state.value = PhoneSetupState()
        startJob = scope.launch {
            while (true) {
                val address = withContext(Dispatchers.IO) { SetupAddress.find() }
                if (address != null) {
                    lateinit var created: LocalSetupServer
                    created = LocalSetupServer(
                        address = address,
                        onAction = { action -> perform(created, action) },
                        exportBackup = if (canExport) ({ export() }) else null
                    )
                    // Açılmadan önce yazılır: bu sırada stop() gelirse sunucu hiç açılmaz
                    server = created
                    val isOpen = try {
                        withContext(Dispatchers.IO) { created.open(scope) }
                    } catch (e: IOException) {
                        Log.w(TAG, "Kurulum sunucusu açılamadı (${e.javaClass.simpleName})")
                        false
                    }
                    if (isOpen) {
                        _state.value = PhoneSetupState(PhoneSetupStatus.WAITING, created.url, created.displayAddress)
                        return@launch
                    }
                }
                _state.value = PhoneSetupState(PhoneSetupStatus.NO_NETWORK)
                delay(NETWORK_RETRY_MS)
            }
        }
    }

    /** Ana iş parçacığında çağrılır. Süren ekleme yarıda kesilmez; sonucu telefona yine gider. */
    fun stop() {
        startJob?.cancel()
        startJob = null
        val old = server
        server = null
        // Bağlantı kapatmak ağ işlemi sayılır
        if (old != null) scope.launch(Dispatchers.IO) { old.stop() }
        _state.value = PhoneSetupState()
    }

    private suspend fun perform(source: LocalSetupServer, action: SetupAction): SetupReply {
        if (!isBusy.compareAndSet(false, true)) {
            return SetupReply(false, "Önceki işlem sürüyor. Bitince yeniden dene.")
        }
        try {
            show(source, PhoneSetupStatus.WORKING, null)
            val result = runAction(action)
            val reply = result.fold(
                onSuccess = { SetupReply(true, it) },
                onFailure = { SetupReply(false, it.message ?: GENERIC_ERROR) }
            )
            show(source, if (reply.isOk) PhoneSetupStatus.DONE else PhoneSetupStatus.FAILED, reply.message)
            return reply
        } finally {
            isBusy.set(false)
        }
    }

    private suspend fun runAction(action: SetupAction): Result<String> = try {
        withTimeoutOrNull(ACTION_TIMEOUT_MS) {
            when (action) {
                is SetupAction.Account -> onAddAccount(action.name, action.server, action.username, action.password)
                is SetupAction.M3u -> onAddM3u(action.name, action.url, action.epgUrl)
                is SetupAction.Restore -> importBackup(action.text)
            }
        } ?: Result.failure(Exception("İşlem çok uzun sürdü. Yeniden dene."))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w(TAG, "Telefondan gelen işlem tamamlanamadı (${e.javaClass.simpleName})")
        Result.failure(Exception(GENERIC_ERROR))
    }

    private suspend fun export(): String? = try {
        exportBackup()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w(TAG, "Yedek hazırlanamadı (${e.javaClass.simpleName})")
        null
    }

    /** Kapatılmış ekranın geç gelen sonucu yeni açılan ekrana yazılmaz. */
    private fun show(source: LocalSetupServer, status: PhoneSetupStatus, message: String?) {
        _state.update { if (server === source) it.copy(status = status, message = message) else it }
    }

    private companion object {
        const val TAG = "PhoneSetup"
        const val NETWORK_RETRY_MS = 3_000L
        const val ACTION_TIMEOUT_MS = 180_000L
        const val GENERIC_ERROR = "İşlem tamamlanamadı. Yeniden dene."
    }
}
