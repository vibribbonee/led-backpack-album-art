package dev.vibribbonee.backpackart

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Follows what one Google Cast device plays, without taking it over: it only says hello and asks for status.
 * Blocking; ends with an [IOException] when the connection does. Has no Android in it.
 */
class CastSession(input: InputStream, private val output: OutputStream, private val onTrack: (Track?) -> Unit) {
    private val input = DataInputStream(input)
    private var number = 0
    private var app: String? = null
    private var last: Track? = null

    class Message(val from: String, val to: String, val topic: String, val text: String)

    fun run() {
        send(DEVICE, CONNECTION, JSONObject().put("type", "CONNECT"))
        ask(DEVICE, RECEIVER)
        while (true) receive(read())
    }

    /** The device hangs up when it hears nothing for a while. */
    fun ping() = send(DEVICE, HEARTBEAT, JSONObject().put("type", "PING"))

    private fun receive(m: Message) {
        val j = runCatching { JSONObject(m.text) }.getOrNull() ?: return
        when (j.optString("type")) {
            "PING" -> send(m.from, HEARTBEAT, JSONObject().put("type", "PONG"))
            "CLOSE" -> if (m.from == app) { app = null; show(null) }
            "RECEIVER_STATUS" -> {
                val apps = j.optJSONObject("status")?.optJSONArray("applications")
                val now = (0 until (apps?.length() ?: 0)).map { apps!!.getJSONObject(it) }.firstOrNull { a ->
                    a.optJSONArray("namespaces")?.let { n -> (0 until n.length()).any { n.getJSONObject(it).optString("name") == MEDIA } } == true
                }?.optString("transportId")
                if (now == app) return
                app = now; show(null)
                if (now != null) { send(now, CONNECTION, JSONObject().put("type", "CONNECT")); ask(now, MEDIA) }
            }
            "MEDIA_STATUS" -> if (m.from == app) j.optJSONArray("status")?.optJSONObject(0).let { s -> show(s?.let(::track)) }
        }
    }

    private fun track(s: JSONObject): Track? {
        val playing = s.optString("playerState") in setOf("PLAYING", "BUFFERING")
        // Updates about pausing or volume leave the song out.
        val d = s.optJSONObject("media")?.optJSONObject("metadata") ?: return last?.copy(playing = playing)
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { d.optString(it).ifBlank { null } }.orEmpty()
        return Track(
            title = text("title"), artist = text("artist", "albumArtist", "subtitle"), album = text("albumName"), art = null,
            artUri = d.optJSONArray("images")?.optJSONObject(0)?.optString("url")?.ifBlank { null }, playing = playing, source = Source.CAST,
        ).takeIf { it.title.isNotEmpty() || it.artUri != null }
    }

    private fun show(t: Track?) { last = t; onTrack(t) }
    private fun ask(to: String, topic: String) = send(to, topic, JSONObject().put("type", "GET_STATUS").put("requestId", ++number))

    private fun send(to: String, topic: String, j: JSONObject) {
        val b = write(Message(ME, to, topic, j.toString()))
        synchronized(output) { output.write(b); output.flush() }
    }

    private fun read(): Message {
        val size = input.readInt()
        if (size !in 1..MAX) throw IOException("Unexpected size")
        return parse(ByteArray(size).also(input::readFully))
    }

    companion object {
        private const val ME = "sender-0"
        private const val DEVICE = "receiver-0"
        private const val CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
        private const val HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        private const val RECEIVER = "urn:x-cast:com.google.cast.receiver"
        private const val MEDIA = "urn:x-cast:com.google.cast.media"
        private const val MAX = 1_000_000

        /** The few protobuf fields Cast uses: 1 version, 2 from, 3 to, 4 topic, 5 kind (0 is text), 6 the text. */
        internal fun write(m: Message): ByteArray {
            val o = ByteArrayOutputStream()
            fun number(v: Int) { var n = v; while (n > 127) { o.write(n and 127 or 128); n = n ushr 7 }; o.write(n) }
            fun text(field: Int, s: String) { val b = s.toByteArray(); o.write(field shl 3 or 2); number(b.size); o.write(b) }
            o.write(1 shl 3); o.write(0)
            text(2, m.from); text(3, m.to); text(4, m.topic)
            o.write(5 shl 3); o.write(0)
            text(6, m.text)
            val body = o.toByteArray()
            return byteArrayOf((body.size ushr 24).toByte(), (body.size ushr 16).toByte(), (body.size ushr 8).toByte(), body.size.toByte()) + body
        }

        internal fun parse(b: ByteArray): Message {
            var at = 0
            fun number(): Int {
                var n = 0; var shift = 0
                while (true) {
                    if (at >= b.size || shift > 28) throw IOException("Unexpected data")
                    val v = b[at++].toInt(); n = n or ((v and 127) shl shift); shift += 7
                    if (v >= 0) return n
                }
            }
            val texts = HashMap<Int, String>()
            while (at < b.size) {
                val tag = number()
                when (tag and 7) {
                    0 -> number()
                    2 -> { val n = number(); if (n < 0 || n > b.size - at) throw IOException("Unexpected data"); texts[tag shr 3] = String(b, at, n, Charsets.UTF_8); at += n }
                    else -> throw IOException("Unexpected data")
                }
            }
            return Message(texts[2].orEmpty(), texts[3].orEmpty(), texts[4].orEmpty(), texts[6].orEmpty())
        }
    }
}
