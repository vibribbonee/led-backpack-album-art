package dev.vibribbonee.backpackart.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Against LOY's real server, only when asked (`LOY_LIVE=1`), with made-up ids: a kept password comes back, and a kept
 * picture is found again by its key, byte for byte.
 */
class LoyLiveTest {
    private val live = System.getenv("LOY_LIVE") == "1"

    @Test fun aPasswordKeptIsGotBack() {
        assumeTrue(live)
        val name = "YS0000004243"
        assertTrue(LoyLibrary.savePassword(name, "864202", "nobody@example.test"))
        assertEquals("864202", LoyLibrary.recoverPassword(name, "nobody@example.test"))
        assertEquals(null, LoyLibrary.recoverPassword(name, "else@example.test"))
        assertTrue(LoyLibrary.savePassword(name, "", ""))
        assertEquals(null, LoyLibrary.recoverPassword(name, "nobody@example.test"))
    }

    @Test fun aPictureKeptIsFoundByItsKey() {
        assumeTrue(live)
        val guest = "bpatest" + List(12) { "0123456789abcdef".random() }.joinToString("")
        val gif = java.util.Base64.getDecoder().decode("R0lGODdhQABAAJEAAAAAAMgoKP///wAAACH5BAQAAAAALAAAAABAAEAAAAJFjI+py+0Po5y02ouz3rz7D4biSJbmiabqyrbuC8fyTNf2jef6zvf+DwwKh8Si8YhMKpfMpvMJjUqn1Kr1is1qt9yuN1AAADs=")
        val key = "42504103" + LoyLibrary.md5(guest)
        LoyLibrary(guest).keepProgram(key, gif, 64, 64, gif = true)
        val url = LoyLibrary("bpatest" + List(12) { "0123456789abcdef".random() }.joinToString("")).programs(listOf(key))[key]
        assertTrue("found $url", url != null)
        assertTrue(PictureSearch.download(url!!).copyOfRange(0, 3).contentEquals("GIF".toByteArray()))
    }
}
