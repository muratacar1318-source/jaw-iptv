package com.tivimax.player.data.repository

import com.tivimax.player.data.model.XtreamAuthResponse

internal const val WRONG_CREDENTIALS_MESSAGE = "Kullanıcı adı veya şifre hatalı."

/** Sunucu aboneliğin bittiğini ya da kapatıldığını bildirdi. [response] hesap ekranının durumu gösterebilmesi içindir. */
class SubscriptionInactiveException(message: String, val response: XtreamAuthResponse) : Exception(message)

/** Panelin hesap durumu aboneliğin bittiğini ya da kapatıldığını söylüyorsa kullanıcı mesajı; yoksa null. */
internal fun subscriptionProblem(status: String?): String? {
    val s = status?.lowercase(java.util.Locale.ROOT) ?: return null
    return when {
        s.contains("expired") -> "Aboneliğinin süresi dolmuş. Sağlayıcınla iletişime geç."
        s.contains("banned") || s.contains("disabled") ->
            "Bu hesap şu an kullanıma kapalı. Sağlayıcınla iletişime geç."
        else -> null
    }
}

/** Giriş yanıtı reddedilmeli mi? Panellerin çoğu süresi dolan hesapta da auth = 1 döner; durum her zaman önce gelir. */
internal fun accountProblem(auth: Int?, status: String?): String? =
    subscriptionProblem(status) ?: if (auth == 1) null else "Giriş başarısız. $WRONG_CREDENTIALS_MESSAGE"

/** Eşitleme hatasının bilinen nedeni abonelik mi? Durum eski kalmış olabilir, bu yüzden bitiş tarihine de bakılır. */
internal fun knownSubscriptionProblem(status: String?, expDate: String?, nowSec: Long): String? {
    subscriptionProblem(status)?.let { return it }
    val exp = expDate?.trim()?.toLongOrNull() ?: return null
    return if (exp in 1..nowSec) subscriptionProblem("expired") else null
}
