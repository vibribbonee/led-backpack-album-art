package dev.vibribbonee.backpackart.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineArtTest {
    @Test fun matchingIgnoresPunctuationButNotVersions() {
        assertTrue(OnlineArt.sameTitle("Déjà Vu", "Deja vu"))
        assertTrue(OnlineArt.sameTitle("Night Drive (feat. Sam)", "Night Drive"))
        assertFalse(OnlineArt.sameTitle("Night Drive (Live)", "Night Drive"))
        assertFalse(OnlineArt.same("", ""))
    }

    @Test fun artistCredits() {
        assertEquals(listOf("Alex & Sam", "Alex"), OnlineArt.artists("Alex & Sam"))
        assertEquals(listOf("Alex"), OnlineArt.artists("Alex"))
    }

    @Test fun onlyKnownHosts() {
        assertTrue(OnlineArt.allowed("cdn-images.dzcdn.net"))
        assertTrue(OnlineArt.allowed("ia800.us.archive.org"))
        assertFalse(OnlineArt.allowed("evildeezer.com"))
        assertFalse(OnlineArt.allowed("deezer.com.example.net"))
    }
}
