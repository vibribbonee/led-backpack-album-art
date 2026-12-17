package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnCoverTest {
    private fun track(title: String, artist: String, album: String) = Track(title, artist, album, null, null, true)
    private val song = track("First Song", "Example Artist", "Example Album")

    @Test fun `small differences between players do not matter`() {
        assertEquals(OwnCover.songKey(song), OwnCover.songKey(track("first song (feat. Guest)", "Example Artist & Guest", "")))
        assertEquals(OwnCover.albumKey(song), OwnCover.albumKey(track("Other", "Example Artist, Guest", "'Example Album'")))
    }

    @Test fun `a song goes before its album`() {
        val s = OwnCover(OwnCover.songKey(song)!!, "s"); val a = OwnCover(OwnCover.albumKey(song)!!, "a")
        val all = listOf(s, a).associateBy { it.key }
        assertEquals(s, OwnCover.find(all, song))
        assertEquals(a, OwnCover.find(all, track("Second Song", "Example Artist", "Example Album")))
        assertNull(OwnCover.find(all, track("First Song", "Someone Else", "Example Album")))
    }

    @Test fun `no album means no album key`() = assertNull(OwnCover.albumKey(track("First Song", "Example Artist", "")))
}
