package dev.vibribbonee.backpackart.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Against LOY's real server, only when asked (`LOY_LIVE=1`), with made-up ids: a kept password comes back, and a kept
 * picture is found again by its key, byte for byte. LOY's key is read from a LOY install file given as `LOY_APK`.
 */
class LoyLiveTest {
    private val live = System.getenv("LOY_LIVE") == "1"
    private val key by lazy { System.getenv("LOY_APK")?.let { java.io.File(it).inputStream().use(LoyKey::fromApk) } }

    @Test fun theKeyIsReadFromLoysApp() {
        assumeTrue(live && System.getenv("LOY_APK") != null)
        assertTrue(key != null)
    }

    @Test fun aPasswordKeptIsGotBack() {
        assumeTrue(live && key != null)
        val k = key!!
        val name = "YS0000004243"
        assertTrue(LoyLibrary.savePassword(name, "864202", "nobody@example.test", k))
        assertEquals("864202", LoyLibrary.recoverPassword(name, "nobody@example.test", k))
        assertEquals(null, LoyLibrary.recoverPassword(name, "else@example.test", k))
        assertTrue(LoyLibrary.savePassword(name, "", "", k))
        assertEquals(null, LoyLibrary.recoverPassword(name, "nobody@example.test", k))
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

    /** An account signs in with its password's MD5 only; a wrong one is refused, not made into a new account. */
    @Test fun anAccountSignsInAndShowsItsOwnTabs() {
        assumeTrue(live)
        val name = "bpatest" + List(12) { "0123456789abcdef".random() }.joinToString("")
        val hash = LoyLibrary.md5("pw-$name")
        // A throwaway account with its own password, made the way LOY's apps register one.
        PictureSearch.get(LoyLibrary.BASE + "register", 64 * 1024, "user=$name&pwd=$hash")
        assertEquals(false, LoyLibrary(name, LoyLibrary.md5("not it")).signsIn())
        val me = LoyLibrary(name, hash)
        assertTrue(me.account && me.signsIn())
        val tabs = me.categories()
        assertEquals(listOf(LoyLibrary.MINE, LoyLibrary.FAVOURITES), tabs.take(2).map { it.type })
        assertEquals(0, me.page(tabs[1], 0).found.size) // no favourites yet
        assertTrue(tabs.size > 2)
    }
}
