package dev.vibribbonee.backpackart.party

import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * The little web server behind joining by QR code: friends open the page in any browser, on the same Wi-Fi or this
 * phone's hotspot, and play without the app. Plain HTTP, polled, a handful of paths. Kept free of Android so it is
 * tested on its own.
 */
object WebJoin {
    data class Request(val method: String, val path: String, val query: Map<String, String>, val body: String)

    /** Reads one request; null when it is not one, or too big. */
    fun read(input: InputStream): Request? {
        val s = BufferedInputStream(input)
        fun line(): String? {
            val b = StringBuilder()
            while (true) {
                val c = s.read(); if (c < 0) return if (b.isEmpty()) null else b.toString()
                if (c == '\n'.code) return b.toString().trimEnd('\r')
                b.append(c.toChar()); if (b.length > 4096) return null
            }
        }
        val first = line()?.split(' ') ?: return null
        if (first.size < 2) return null
        var length = 0
        while (true) {
            val h = line() ?: return null
            if (h.isEmpty()) break
            val (k, v) = h.split(':', limit = 2).let { if (it.size < 2) return@let listOf("", "") else it }
            if (k.trim().equals("Content-Length", true)) length = v.trim().toIntOrNull() ?: 0
        }
        if (length > 16_384) return null
        val body = ByteArray(length); var at = 0
        while (at < length) { val n = s.read(body, at, length - at); if (n < 0) break; at += n }
        val target = first[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        return Request(first[0], path, query, String(body, 0, at, Charsets.UTF_8))
    }

    fun respond(out: OutputStream, status: Int, type: String, body: ByteArray) {
        val reason = when (status) { 200 -> "OK"; 404 -> "Not Found"; 409 -> "Conflict"; else -> "Bad Request" }
        out.write("HTTP/1.1 $status $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(body); out.flush()
    }

    /** A random word that keeps one browser from playing as another. */
    fun token(random: java.util.Random = java.security.SecureRandom()) = (1..12).map { "abcdefghijkmnpqrstuvwxyz23456789"[random.nextInt(32)] }.joinToString("")
}
