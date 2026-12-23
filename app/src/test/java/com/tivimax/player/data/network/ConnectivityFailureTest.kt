package com.tivimax.player.data.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ConnectivityFailureTest {

    @Test
    fun `baglanamama ve zaman asimi sayilir`() {
        assertTrue(isConnectivityFailure(SocketTimeoutException()))
        assertTrue(isConnectivityFailure(ConnectException()))
        assertTrue(isConnectivityFailure(UnknownHostException()))
    }

    @Test
    fun `yarida kesilen govde ve sunucu hatasi sayilmaz`() {
        assertFalse(isConnectivityFailure(IOException("Eksik indirme")))
        assertFalse(isConnectivityFailure(EOFException()))
        assertFalse(isConnectivityFailure(Exception("HTTP Hatası: 502")))
        assertFalse(isConnectivityFailure(null))
    }

    @Test
    fun `yaniti geciken sunucu ulasilamaz sayilmaz`() {
        assertFalse(isServerUnreachable(SocketTimeoutException("timeout")))
        assertFalse(isServerUnreachable(SocketTimeoutException("Read timed out")))
        assertFalse(isServerUnreachable(SocketTimeoutException()))
        assertTrue(isServerUnreachable(SocketTimeoutException("failed to connect to /10.0.0.1 (port 80) after 10000ms")))
        assertTrue(isServerUnreachable(SocketTimeoutException("Connect timed out")))
        assertTrue(isServerUnreachable(ConnectException()))
        assertTrue(isServerUnreachable(UnknownHostException()))
    }
}
