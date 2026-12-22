package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.protocol.Packets

/**
 * Turns a frame into live-drawing packets: only the LEDs that changed, one packet per colour. Boxes start and end on
 * whole bytes of the mask.
 */
object LiveDiff {
    private const val BAND = 8

    /** One packet and the LEDs it paints, so a frame can go out over several bursts. */
    class Piece(val command: Packets.Command, val leds: IntArray, val colour: Int, val strip: Int)

    fun commands(before: IntArray?, now: IntArray, width: Int = 64, height: Int = 64): List<Packets.Command> =
        pieces(before, now, width, height).map { it.command }

    fun pieces(before: IntArray?, now: IntArray, width: Int = 64, height: Int = 64): List<Piece> {
        val out = mutableListOf<Piece>()
        var ground: Int? = null
        if (before == null) {
            ground = now.groupBy { it }.maxBy { it.value.size }.key
            out += Piece(Packets.liveFill(ground, 0, 0, width - 1, height - 1), IntArray(now.size) { it }, ground, -1)
        }
        val changed = HashMap<Int, MutableList<Int>>()
        for (i in now.indices) {
            val c = now[i]
            if (if (before == null) c != ground else c != before[i]) changed.getOrPut(c) { mutableListOf() } += i
        }
        // In strips of 8 rows, so no mask is over 64 bytes: the backpack does not answer one of 512.
        for ((colour, at) in changed) for ((band, strip) in at.groupBy { it / width / BAND }) {
            var x0 = width; var y0 = height; var x1 = -1; var y1 = -1
            for (i in strip) { val x = i % width; val y = i / width; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
            x0 = x0 / 8 * 8; x1 = minOf(width - 1, x1 / 8 * 8 + 7)
            val w = x1 - x0 + 1; val h = y1 - y0 + 1
            val leds = strip.toIntArray()
            if (strip.size == w * h) { out += Piece(Packets.liveFill(colour, x0, y0, x1, y1), leds, colour, band); continue }
            val rowBytes = (w + 7) / 8
            val mask = ByteArray(rowBytes * h)
            for (i in strip) {
                val x = i % width - x0; val y = i / width - y0
                mask[y * rowBytes + x / 8] = (mask[y * rowBytes + x / 8].toInt() or (0x80 shr (x % 8))).toByte()
            }
            out += Piece(Packets.liveMask(colour, x0, y0, x1, y1, mask), leds, colour, band)
        }
        return out
    }

    /**
     * At most [count] of [all], the screen fill first, then strip by strip from [turn] on, so when a frame is too
     * big for one burst every part of the screen gets its go instead of the top always winning.
     */
    fun pick(all: List<Piece>, count: Int, turn: Int, strips: Int = 8): List<Piece> =
        all.sortedBy { if (it.strip < 0) -1 else Math.floorMod(it.strip - turn, strips) }.take(count)

    /** What the backpack shows once [sent] arrived on top of [before] (null: not known, so all unknown). */
    fun applied(before: IntArray?, sent: List<Piece>, size: Int): IntArray {
        val out = before?.copyOf() ?: IntArray(size) { UNKNOWN }
        for (p in sent) for (i in p.leds) out[i] = p.colour
        return out
    }

    /** After [sent] failed part way: which of its LEDs arrived is not known. */
    fun unsure(before: IntArray, sent: List<Piece>): IntArray {
        val out = before.copyOf()
        for (p in sent) for (i in p.leds) out[i] = UNKNOWN
        return out
    }

    /** After a burst from [before] to [now] failed part way: the LEDs it would have changed are not known. */
    fun unsure(before: IntArray, now: IntArray) = IntArray(before.size) { if (before[it] == now[it]) before[it] else UNKNOWN }

    /**
     * [frame] with each colour channel cut to [levels] steps. Fewer colours means fewer packets; full and off stay
     * exact, so the games' own colours barely move.
     */
    fun thin(frame: IntArray, levels: Int): IntArray {
        if (levels >= 256) return frame
        val step = IntArray(256) { v -> ((v * (levels - 1) + 127) / 255) * 255 / (levels - 1) }
        return IntArray(frame.size) { val c = frame[it]; step[c shr 16 and 255] shl 16 or (step[c shr 8 and 255] shl 8) or step[c and 255] }
    }

    /** No colour: always differs, so it is always sent again. */
    const val UNKNOWN = -1
}

/**
 * How much one live burst may carry. It learns how many packets the backpack takes in about [TARGET_MS] and never
 * sends more: a frame that does not fit goes on in the next burst instead of making everything wait for it.
 * When frames keep not fitting, colours get coarser; after a calm spell they come back.
 */
class LiveBudget {
    var packets = START; private set
    var levels = FINE; private set
    var turn = 0; private set
    private var calm = 0
    private var behind = 0

    /** After a burst of [sent] packets, taking [ms], out of the [wanted] the frame needed. */
    fun after(sent: Int, ms: Long, ok: Boolean, wanted: Int) {
        turn++
        if (!ok) { packets = maxOf(MIN, packets / 2); behind++ }
        else if (sent > 0) {
            val fits = (sent * TARGET_MS / ms.coerceAtLeast(1)).toInt()
            packets = (packets + fits + 1) / 2 coerceIn MIN..MAX // half way to what fitted: one odd burst does not swing it
        }
        if (wanted > packets * 2) { behind++; calm = 0 } else { calm++; if (calm > 20) behind = 0 }
        if (behind >= 4 && levels > COARSE) { levels = COARSE; behind = 0; calm = 0 }
        else if (levels < FINE && calm >= CALM_BURSTS) { levels = FINE; calm = 0 }
    }

    private infix fun Int.coerceIn(r: IntRange) = coerceIn(r.first, r.last)

    companion object {
        const val START = 12
        const val MIN = 4
        const val MAX = 48
        const val TARGET_MS = 150L
        /** Colour steps per channel; games use full colours, so 16 looks the same and merges effect shades. */
        const val FINE = 16
        const val COARSE = 8
        const val CALM_BURSTS = 60
    }
}
