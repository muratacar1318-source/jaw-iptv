package com.tivimax.player.data.network

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Sunucuya hiç bağlanılamadı ya da süresinde yanıt gelmedi mi? Bozuk yanıt ve yarıda kesilen gövde de
 * IOException'dır ama burada sayılmaz: onlarda sunucu ayaktadır ve başka yoldan denemek işe yarayabilir.
 */
internal fun isConnectivityFailure(e: Throwable?): Boolean =
    e is SocketTimeoutException || e is ConnectException || e is UnknownHostException || e is NoRouteToHostException

/**
 * Sunucuyla bağlantı hiç kurulamadı mı? Bağlanıp yanıtı geciktiren sunucu sayılmaz. Bağlanma ve okuma zaman aşımı
 * aynı istisnadır; bağlanmada iletide "connect" geçer ("failed to connect to…", "Connect timed out").
 */
internal fun isServerUnreachable(e: Throwable?): Boolean = when (e) {
    is SocketTimeoutException -> e.message?.contains("connect", ignoreCase = true) == true
    else -> isConnectivityFailure(e)
}
