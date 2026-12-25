package com.tivimax.player.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Response
import kotlin.coroutines.resumeWithException

/**
 * [Call.execute] karşılığı; coroutine iptal edilince çağrı da kesilir (yoksa 90 sn'ye kadar arka planda sürer).
 * Çağrı `enqueue` ile değil IO havuzunda yürütülür: `enqueue` sunucu başına 5 istekle sınırlıdır ve beklenmeyen
 * istisnayı kendi iş parçacığında fırlatıp uygulamayı kapatır. Gövde okunurken gelen iptal çağrıyı kesmez.
 */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    Dispatchers.IO.asExecutor().execute {
        try {
            val response = execute()
            // İptalden sonra gelen yanıt kimseye ulaşmaz; bağlantısı açık kalmasın
            cont.resume(response) { _, late, _ -> late.close() }
        } catch (e: Throwable) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }
}
