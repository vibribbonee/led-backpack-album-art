package dev.vibribbonee.backpackart.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleVideoTest {
    @Test fun `takes the album's own square video only`() {
        val own = """x"videoArtwork":{"dictionary":{"motionDetailSquare":{"previewFrame":{"url":"https://example.com/p.png"},"video":"https://example.com/a/m.m3u8"}}}"""
        assertEquals("https://example.com/a/m.m3u8", AppleVideo.playlist(own))
        assertNull(AppleVideo.playlist("""x"videoArtwork":null,"more":[$own]"""))
        assertNull(AppleVideo.playlist("nothing"))
    }

    @Test fun `picks the smallest common format`() {
        val master = """#EXTM3U
            |#EXT-X-STREAM-INF:CODECS="hvc1.2",RESOLUTION=200x200
            |h.m3u8
            |#EXT-X-STREAM-INF:CODECS="avc1.64",RESOLUTION=960x960
            |big.m3u8
            |#EXT-X-STREAM-INF:CODECS="avc1.64",RESOLUTION=486x486
            |small.m3u8""".trimMargin()
        assertEquals("https://example.com/a/small.m3u8", AppleVideo.smallest(master, "https://example.com/a/m.m3u8"))
    }

    @Test fun `downloads no more than needed`() {
        val list = "#EXTM3U\n#EXT-X-MAP:URI=\"v.mp4\",BYTERANGE=\"100@0\"\n" + (0 until 5).joinToString("") { "#EXTINF:2.5,\n#EXT-X-BYTERANGE:1000@${100 + it * 1000}\nv.mp4\n" }
        val p = AppleVideo.start(list, "https://example.com/a/s.m3u8", 6.0)!!
        assertEquals("https://example.com/a/v.mp4", p.url)
        assertEquals(3100, p.bytes)
    }

    @Test fun `plain http is for home addresses only`() {
        for (h in listOf("192.168.1.5", "10.0.0.2", "172.16.4.4")) assertTrue(h, OnlineArt.isHome(h))
        for (h in listOf("8.8.8.8", "172.32.0.1", "home.example.com", "192.168.1", "127.0.0.1")) assertFalse(h, OnlineArt.isHome(h))
    }

    @Test fun `editions count as the same album`() {
        assertTrue(OnlineArt.sameAlbum("Example (Deluxe Edition)", "Example"))
        assertTrue(OnlineArt.sameAlbum("Example - Single", "Example"))
        assertFalse(OnlineArt.sameAlbum("Example II", "Example"))
    }
}
