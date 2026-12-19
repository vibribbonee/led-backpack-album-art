package dev.vibribbonee.backpackart.party

import dev.vibribbonee.backpackart.image.Qr
import dev.vibribbonee.backpackart.image.QrPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class WebJoinTest {
    private fun read(s: String) = WebJoin.read(s.toByteArray().inputStream())

    @Test fun readsAPostWithItsBody() {
        val r = read("POST /in?p=2&t=abc%20d HTTP/1.1\r\nHost: x\r\nContent-Length: 6\r\n\r\nD\nB 1\nX")!!
        assertEquals("POST", r.method); assertEquals("/in", r.path)
        assertEquals(mapOf("p" to "2", "t" to "abc d"), r.query)
        assertEquals("D\nB 1\n", r.body)
    }

    @Test fun refusesNonsense() {
        assertNull(read(""))
        assertNull(read("GET\r\n\r\n"))
        assertNull(read("POST /in HTTP/1.1\r\nContent-Length: 999999\r\n\r\n"))
    }

    @Test fun answersWithLength() {
        val out = ByteArrayOutputStream(); WebJoin.respond(out, 200, "text/plain", "hi".toByteArray())
        assertTrue(out.toString().startsWith("HTTP/1.1 200 OK\r\n")); assertTrue(out.toString().endsWith("Content-Length: 2\r\nCache-Control: no-store\r\nConnection: close\r\n\r\nhi"))
    }

    @Test fun tokensDiffer() = assertTrue(WebJoin.token() != WebJoin.token())

    @Test fun qrHasItsFindersAndFitsThePanel() {
        val q = Qr.of("http://192.168.43.1:8080/")!!
        assertEquals(25, q.size)
        for ((x, y) in listOf(0 to 0, 18 to 0, 0 to 18)) {
            assertTrue((0..6).all { q[x + it, y] && q[x, y + it] }) // the dark outer ring
            assertTrue(!q[x + 1, y + 1] && q[x + 3, y + 3])
        }
        val p = QrPicture.draw("http://192.168.43.1:8080/", 64, 64)!!
        assertEquals(0xFFFFFF, p.frames[0].rgb[0]) // lit border, the light quiet zone
        assertNull(Qr.of("x".repeat(200)))
    }

    @Test fun reedSolomonMatchesTheStandardExample() {
        // "HELLO WORLD" at 1-M, from the QR specification's worked example.
        val data = intArrayOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17)
        assertEquals(listOf(196, 35, 39, 119, 235, 215, 231, 226, 93, 23), Qr.reedSolomon(data, 10).toList())
    }

    @Test fun wifiLoginIsEscaped() {
        assertEquals("WIFI:T:WPA;S:Cafe\\;Bar;P:a\\:b;;", dev.vibribbonee.backpackart.image.QrText.wifi("Cafe;Bar", "a:b"))
        assertEquals("WIFI:T:nopass;S:Open;;", dev.vibribbonee.backpackart.image.QrText.wifi("Open", ""))
    }
}
