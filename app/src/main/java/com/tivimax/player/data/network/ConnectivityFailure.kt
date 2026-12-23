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
