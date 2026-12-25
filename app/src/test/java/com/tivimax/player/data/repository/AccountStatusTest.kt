package com.tivimax.player.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountStatusTest {

    @Test
    fun `etkin hesap kabul edilir`() {
        assertNull(accountProblem(1, "Active"))
        assertNull(accountProblem(1, null))
        assertNull(accountProblem(1, ""))
    }

    @Test
    fun `suresi dolan hesap auth 1 olsa da reddedilir`() {
        assertTrue(accountProblem(1, "Expired")!!.contains("süresi dolmuş"))
        assertTrue(accountProblem(0, "expired")!!.contains("süresi dolmuş"))
    }

    @Test
    fun `kapatilan hesap auth 1 olsa da reddedilir`() {
        assertTrue(accountProblem(1, "Banned")!!.contains("kullanıma kapalı"))
        assertTrue(accountProblem(1, "DISABLED")!!.contains("kullanıma kapalı"))
    }

    @Test
    fun `durumsuz ret sifre hatasidir`() {
        assertEquals("Giriş başarısız. Kullanıcı adı veya şifre hatalı.", accountProblem(0, null))
        assertEquals("Giriş başarısız. Kullanıcı adı veya şifre hatalı.", accountProblem(null, "Active"))
    }

    @Test
    fun `esitleme hatasinda bitis tarihi gectiyse abonelik nedeni bilinir`() {
        assertTrue(knownSubscriptionProblem("Active", "100", nowSec = 200)!!.contains("süresi dolmuş"))
        assertNull(knownSubscriptionProblem("Active", "300", nowSec = 200))
        assertNull(knownSubscriptionProblem("Active", "0", nowSec = 200))
        assertNull(knownSubscriptionProblem("", "", nowSec = 200))
        assertTrue(knownSubscriptionProblem("Banned", "300", nowSec = 200)!!.contains("kapalı"))
    }
}
