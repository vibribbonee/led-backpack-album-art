package dev.vibribbonee.backpackart

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException

class CastSessionTest {
    private val media = "urn:x-cast:com.google.cast.media"
    private fun message(from: String, text: String) = CastSession.write(CastSession.Message(from, "sender-0", "topic", text))
    private val app = """{"type":"RECEIVER_STATUS","status":{"applications":[{"transportId":"app-1","namespaces":[{"name":"$media"}]}]}}"""
    private fun song(state: String, extra: String) = """{"type":"MEDIA_STATUS","status":[{"playerState":"$state"$extra}]}"""
    private val meta = ""","media":{"metadata":{"title":"Example Söng","artist":"Example Artist","albumName":"Example Album","images":[{"url":"https://example.com/a.jpg"}]}}"""

    /** Plays a conversation and returns what was reported and what was sent. */
    private fun talk(vararg m: ByteArray): Pair<List<Track?>, List<CastSession.Message>> {
        val seen = ArrayList<Track?>(); val out = ByteArrayOutputStream()
        runCatching { CastSession(ByteArrayInputStream(m.fold(ByteArray(0)) { a, b -> a + b }), out) { seen += it }.run() }
            .exceptionOrNull().let { assertTrue("$it", it is EOFException) }
        val sent = ArrayList<CastSession.Message>(); val d = DataInputStream(ByteArrayInputStream(out.toByteArray()))
        while (d.available() > 0) sent += CastSession.parse(ByteArray(d.readInt()).also(d::readFully))
        return seen to sent
    }

    @Test fun `finds the song of a running app`() {
        val (seen, sent) = talk(message("receiver-0", app), message("app-1", song("PLAYING", meta)))
        val t = seen.last()!!
        assertEquals(listOf("Example Söng", "Example Artist", "Example Album", "https://example.com/a.jpg"), listOf(t.title, t.artist, t.album, t.artUri))
        assertTrue(t.playing); assertEquals(Source.CAST, t.source)
        assertEquals(listOf("receiver-0", "receiver-0", "app-1", "app-1"), sent.map { it.to })
    }

    @Test fun `only ever asks, never controls`() {
        val (_, sent) = talk(message("receiver-0", app), message("app-1", song("PLAYING", meta)), message("receiver-0", """{"type":"PING"}"""))
        assertEquals(setOf("CONNECT", "GET_STATUS", "PONG"), sent.map { JSONObject(it.text).getString("type") }.toSet())
    }

    @Test fun `a pause keeps the song, and closing the app ends it`() {
        val (seen, _) = talk(message("receiver-0", app), message("app-1", song("PLAYING", meta)), message("app-1", song("PAUSED", "")), message("app-1", """{"type":"CLOSE"}"""))
        assertEquals("Example Söng", seen[seen.size - 2]!!.title)
        assertEquals(false, seen[seen.size - 2]!!.playing)
        assertNull(seen.last())
    }

    @Test fun `long messages survive`() {
        val m = CastSession.Message("a", "b", "c", "x".repeat(70_000))
        assertEquals(m.text, CastSession.parse(CastSession.write(m).drop(4).toByteArray()).text)
    }
}
