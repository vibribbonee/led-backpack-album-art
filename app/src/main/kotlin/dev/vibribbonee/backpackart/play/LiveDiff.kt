package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.protocol.Packets

/**
 * Turns a frame into live-drawing packets: only the LEDs that changed, one packet per colour. Boxes start and end on
 * whole bytes of the mask.
 */
object LiveDiff {
    private const val BAND = 8
    fun commands(before: IntArray?, now: IntArray, width: Int = 64, height: Int = 64): List<Packets.Command> {
        val out = mutableListOf<Packets.Command>()
        var ground: Int? = null
        if (before == null) {
            ground = now.groupBy { it }.maxBy { it.value.size }.key
            out += Packets.liveFill(ground, 0, 0, width - 1, height - 1)
        }
        val changed = HashMap<Int, MutableList<Int>>()
        for (i in now.indices) {
            val c = now[i]
            if (if (before == null) c != ground else c != before[i]) changed.getOrPut(c) { mutableListOf() } += i
        }
        // In strips of 8 rows, so no mask is over 64 bytes: the backpack does not answer one of 512.
        for ((colour, at) in changed) for (strip in at.groupBy { it / width / BAND }.values) {
            var x0 = width; var y0 = height; var x1 = -1; var y1 = -1
            for (i in strip) { val x = i % width; val y = i / width; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
            x0 = x0 / 8 * 8; x1 = minOf(width - 1, x1 / 8 * 8 + 7)
            val w = x1 - x0 + 1; val h = y1 - y0 + 1
            if (strip.size == w * h) { out += Packets.liveFill(colour, x0, y0, x1, y1); continue }
            val rowBytes = (w + 7) / 8
            val mask = ByteArray(rowBytes * h)
            for (i in strip) {
                val x = i % width - x0; val y = i / width - y0
                mask[y * rowBytes + x / 8] = (mask[y * rowBytes + x / 8].toInt() or (0x80 shr (x % 8))).toByte()
            }
            out += Packets.liveMask(colour, x0, y0, x1, y1, mask)
        }
        return out
    }

    /** After a burst from [before] to [now] failed part way: the LEDs it would have changed are not known. */
    fun unsure(before: IntArray, now: IntArray) = IntArray(before.size) { if (before[it] == now[it]) before[it] else UNKNOWN }

    /** No colour: always differs, so it is always sent again. */
    private const val UNKNOWN = -1
}
