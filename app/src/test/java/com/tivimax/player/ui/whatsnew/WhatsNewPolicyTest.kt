package com.tivimax.player.ui.whatsnew

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewPolicyTest {
    @Test
    fun `eski surumden gelene bir kez gosterilir`() {
        assertTrue(WhatsNewPolicy.shouldShow(seenEdition = null, hadPlaylist = true))
        assertFalse(WhatsNewPolicy.shouldShow(seenEdition = WHATS_NEW_EDITION, hadPlaylist = true))
    }

    @Test
    fun `yeni kuruluma gosterilmez`() {
        assertFalse(WhatsNewPolicy.shouldShow(seenEdition = null, hadPlaylist = false))
    }

    @Test
    fun `sonraki buyuk surumde yeniden gosterilir`() {
        assertTrue(WhatsNewPolicy.shouldShow(seenEdition = WHATS_NEW_EDITION - 1, hadPlaylist = true))
    }
}
