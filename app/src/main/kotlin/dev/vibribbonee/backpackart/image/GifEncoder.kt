package dev.vibribbonee.backpackart.image

import java.io.ByteArrayOutputStream

/** Small looping-GIF writer with one shared palette, which is all a 64×64 panel needs. */
object GifEncoder {
    class Frame(val rgb: IntArray, val delayMs: Int)

    fun encode(width: Int, height: Int, frames: List<Frame>): ByteArray {
        val palette = Palette.of(frames)
        val bits = maxOf(2, 32 - Integer.numberOfLeadingZeros(maxOf(1, palette.colors.size - 1)))
        val out = ByteArrayOutputStream()
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        out.le16(width); out.le16(height)
        out.write(0x80 or 0x70 or (bits - 1)); out.write(0); out.write(0)
        for (i in 0 until (1 shl bits)) {
            val c = palette.colors.getOrElse(i) { 0 }
            out.write(c shr 16); out.write(c shr 8); out.write(c)
        }
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 11)); out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 1, 0, 0, 0))
        for (f in frames) {
            out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0x04))
            out.le16((f.delayMs / 10).coerceIn(2, 65535)); out.write(0); out.write(0)
            out.write(0x2C); out.le16(0); out.le16(0); out.le16(width); out.le16(height); out.write(0)
            out.write(bits)
            lzw(ByteArray(f.rgb.size) { palette.index(f.rgb[it]).toByte() }, bits, out)
        }
        out.write(0x3B)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.le16(v: Int) { write(v); write(v shr 8) }

    private fun lzw(px: ByteArray, bits: Int, out: ByteArrayOutputStream) {
        val clear = 1 shl bits
        val block = ByteArrayOutputStream()
        var acc = 0; var held = 0
        fun emit(code: Int, size: Int) {
            acc = acc or (code shl held); held += size
            while (held >= 8) { block.write(acc); acc = acc ushr 8; held -= 8 }
        }
        val dict = HashMap<Int, Int>()
        var size = bits + 1; var next = clear + 2
        emit(clear, size)
        var prefix = px[0].toInt() and 0xFF
        for (i in 1 until px.size) {
            val k = px[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val known = dict[key]
            if (known != null) { prefix = known; continue }
            emit(prefix, size)
            if (next < 4096) {
                if (next == 1 shl size) size++
                dict[key] = next++
            } else {
                emit(clear, size); dict.clear(); size = bits + 1; next = clear + 2
            }
            prefix = k
        }
        emit(prefix, size)
        // The decoder adds one more entry for that last code, which may widen the end marker.
        if (next < 4096 && next == 1 shl size) size++
        emit(clear + 1, size)
        if (held > 0) block.write(acc)
        val data = block.toByteArray()
        var at = 0
        while (at < data.size) {
            val n = minOf(255, data.size - at)
            out.write(n); out.write(data, at, n); at += n
        }
        out.write(0)
    }
}

/**
 * The colours as they are when there are 256 or fewer (text, drawings, pixel art); otherwise a median-cut palette
 * over every frame, on 5-bit channels.
 */
class Palette private constructor(
    val colors: List<Int>,
    private val lookup: ByteArray,
    private val exact: Map<Int, Int>? = null,
) {
    fun index(rgb: Int) = exact?.get(rgb and 0xFFFFFF) ?: (lookup[bucket(rgb)].toInt() and 0xFF)

    companion object {
        private fun bucket(c: Int) = (c shr 9 and 0x7C00) or (c shr 6 and 0x3E0) or (c shr 3 and 0x1F)

        private class Entry(val key: Int, val n: Int, val r: Int, val g: Int, val b: Int) {
            fun channel(i: Int) = if (i == 0) r else if (i == 1) g else b
        }

        private class Box(val e: List<Entry>) {
            val widest: Int
            val span: Int
            val weight = e.sumOf { it.n.toLong() }
            init {
                var best = 0; var bestSpan = -1
                for (c in 0..2) {
                    val s = e.maxOf { it.channel(c) } - e.minOf { it.channel(c) }
                    if (s > bestSpan) { best = c; bestSpan = s }
                }
                widest = best; span = bestSpan
            }
        }

        fun of(frames: List<GifEncoder.Frame>): Palette = exact(frames) ?: cut(frames)

        /** [px] in at most [colours] colours, by the same median cut. */
        fun reduce(px: IntArray, colours: Int): IntArray {
            val frames = listOf(GifEncoder.Frame(px, 0))
            if (px.distinctBy { it and 0xFFFFFF }.size <= colours) return px
            val p = cut(frames, colours)
            return IntArray(px.size) { p.colors[p.index(px[it])] }
        }

        private fun exact(frames: List<GifEncoder.Frame>): Palette? {
            val seen = LinkedHashMap<Int, Int>()
            for (f in frames) for (c in f.rgb) {
                val k = c and 0xFFFFFF
                if (k !in seen) { if (seen.size == 256) return null; seen[k] = seen.size }
            }
            return Palette(seen.keys.toList(), ByteArray(0), seen)
        }

        private fun cut(frames: List<GifEncoder.Frame>, most: Int = 256): Palette {
            val n = IntArray(32768); val r = LongArray(32768); val g = LongArray(32768); val b = LongArray(32768)
            for (f in frames) for (c in f.rgb) {
                val k = bucket(c); n[k]++
                r[k] += (c shr 16 and 255).toLong(); g[k] += (c shr 8 and 255).toLong(); b[k] += (c and 255).toLong()
            }
            val used = (0 until 32768).filter { n[it] > 0 }
                .map { Entry(it, n[it], (r[it] / n[it]).toInt(), (g[it] / n[it]).toInt(), (b[it] / n[it]).toInt()) }
            val boxes = arrayListOf(Box(used))
            while (boxes.size < most) {
                val box = boxes.filter { it.e.size > 1 && it.span > 0 }.maxByOrNull { it.span * Math.sqrt(it.weight.toDouble()) } ?: break
                boxes.remove(box)
                val sorted = box.e.sortedBy { it.channel(box.widest) }
                var acc = 0L; var cut = 1
                for (i in 0 until sorted.size - 1) { acc += sorted[i].n; cut = i + 1; if (acc * 2 >= box.weight) break }
                boxes += Box(sorted.subList(0, cut)); boxes += Box(sorted.subList(cut, sorted.size))
            }
            val lookup = ByteArray(32768)
            val colors = boxes.mapIndexed { i, box ->
                box.e.forEach { lookup[it.key] = i.toByte() }
                fun avg(c: Int) = (box.e.sumOf { it.channel(c).toLong() * it.n } / box.weight).toInt()
                (avg(0) shl 16) or (avg(1) shl 8) or avg(2)
            }
            return Palette(colors, lookup)
        }
    }
}
