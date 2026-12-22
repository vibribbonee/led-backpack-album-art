package dev.vibribbonee.backpackart.protocol

/** One reply from the backpack. [error] is null when the command was accepted. */
class Reply(val sno: Int, val error: Int?, val fields: Map<Int, ByteArray>, val unsolicited: Boolean) {
    /** "id,version,..,options" as plain text. Options include HS (fast transfer) and pwd. */
    val info: List<String>? get() = fields[0x0A]?.toString(Charsets.US_ASCII)?.split(',')
    val size: Pair<Int, Int>? get() = fields[0x1B]?.takeIf { it.size >= 5 }?.let { it.le16At(1) to it.le16At(3) }
    val brightness: Int? get() = fields[0x06]?.takeIf { it.size == 2 && it.u8(0) == 0 }?.u8(1)
    val power: Boolean? get() = fields[0x04]?.takeIf { it.size == 2 && it.u8(0) == 0 }?.let { it.u8(1) != 0 }
    /** When the screen is on by itself each day, in minutes after midnight: the first window, if any. */
    val screenTimes: Pair<Int, Int>? get() = fields[0x04]?.takeIf { it.size >= 6 && it.u8(0) in 1..16 && it.size == 2 + 4 * it.u8(0) }
        ?.let { (it.u8(2) * 60 + it.u8(3)) to (it.u8(4) * 60 + it.u8(5)) }
    /** Quarter turns. */
    /** Power-on state (0 off, 1 on, 2 as last time) and whether a remote works with the screen off. Read as the set looks; not seen yet. */
    val powerOn: Pair<Int, Boolean>? get() = fields[0x04]?.takeIf { it.size == 3 && it.u8(0) == 0x80 }?.let { it.u8(1) to (it.u8(2) != 0) }
    /** Minutes after switching on before it hides from Bluetooth scans; 0 never. */
    val hideAfter: Int? get() = fields[0x34]?.takeIf { it.size == 2 && it.u8(0) == 0 }?.u8(1)
    val rotation: Int? get() = fields[0x2F]?.takeIf { it.size == 1 }?.u8(0)
    val playback: Playback? get() = fields[0x36]?.takeIf { it.size >= 2 }
        ?.let { Playback(it.u8(0), it.u8(1), it.drop(2).map { b -> (b.toInt() and 0xFF) + 1 }) }

    /** Used program numbers with their 20-byte keys. Empty programs come back with a blank key. */
    val storedKeys: Map<Int, ByteArray>? get() = fields[0x35]?.takeIf { it.size >= 21 }?.let { f ->
        (0..f.size - 21 step 21).associate { f.u8(it) + 1 to f.copyOfRange(it + 1, it + 21) }
            .filterValues { key -> key.any { it != 0.toByte() } }
    }

    companion object {
        const val WRONG_PASSWORD = 13
        const val PASSWORD_NEEDED = 14
        const val UNREADABLE = 255
        /** The vendor app carries on after this one (seen when there is nothing to delete). */
        const val HARMLESS = 3
    }
}

/** @param ids program numbers, counted from 1 as in the vendor app. */
data class Playback(val mode: Int, val index: Int, val ids: List<Int>) {
    fun text() = (listOf(mode, index) + ids).joinToString(",")

    companion object {
        fun parse(text: String?) = text?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size >= 3 }
            ?.let { Playback(it[0], it[1], it.drop(2)) }
    }
}

/** Glues notification fragments back together. Not thread safe; feed it from one place. */
class ReplyReader {
    private var pending = ByteArray(0)

    fun feed(chunk: ByteArray): List<Reply> {
        // A module that has just rebooted sends modem-style "AT" text.
        if (pending.isEmpty() && chunk.size >= 2 && chunk.u8(0) == 'A'.code && chunk.u8(1) == 'T'.code) return emptyList()
        var buf = pending + chunk
        val out = ArrayList<Reply>()
        while (true) {
            val start = findHeader(buf)
            if (start < 0) {
                // Keep a trailing 0xAA: its 0x55 may be in the next fragment.
                buf = if (buf.isNotEmpty() && buf.u8(buf.size - 1) == 0xAA) bytes(0xAA) else ByteArray(0)
                break
            }
            if (start > 0) buf = buf.copyOfRange(start, buf.size)
            if (buf.size < 6) break
            val len = buf.le16At(4) + 6
            if (len !in 10..MAX_REPLY) { buf = buf.copyOfRange(2, buf.size); continue }
            if (buf.size < len) break
            val reply = parse(buf.copyOfRange(0, len))
            if (reply == null) { buf = buf.copyOfRange(2, buf.size); continue }
            out += reply
            buf = buf.copyOfRange(len, buf.size)
        }
        pending = buf
        return out
    }

    private fun findHeader(b: ByteArray): Int {
        for (i in 0 until b.size - 1) if (b.u8(i) == 0xAA && b.u8(i + 1) == 0x55) return i
        return -1
    }

    private fun parse(p: ByteArray): Reply? {
        val checked = p.u8(8) and 0x80 != 0 && p.size >= 12
        if (checked) {
            var sum = 0
            for (i in 0 until p.size - 2) sum += p.u8(i)
            if (sum and 0xFFFF != p.le16At(p.size - 2)) return null
        }
        val end = if (checked) p.size - 2 else p.size
        val sno = p.le16At(6)
        if (end <= 10) return Reply(sno, Reply.UNREADABLE, emptyMap(), false)
        return when (p.u8(9)) {
            0x82, 0x84 -> Reply(sno, p.u8(10).takeIf { it != 0 }, emptyMap(), false)
            0x83 -> fields(p, end).let { Reply(sno, if (it.isEmpty() && end == 11) p.u8(10) else null, it, false) }
            0x06 -> Reply(sno, null, fields(p, end), true)
            else -> Reply(sno, null, emptyMap(), true)
        }
    }

    private fun fields(p: ByteArray, end: Int): Map<Int, ByteArray> {
        val out = LinkedHashMap<Int, ByteArray>()
        var at = 10
        while (at + 1 < end) {
            val tag = p.u8(at++)
            var len = p.u8(at++)
            if (len == 129 && at < end) len = p.u8(at++)
            else if (len == 130 && at + 1 < end) { len = p.le16At(at); at += 2 }
            if (at + len > end) break
            out[tag] = p.copyOfRange(at, at + len)
            at += len
        }
        return out
    }

    private companion object { const val MAX_REPLY = 8192 }
}
