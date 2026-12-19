package dev.vibribbonee.backpackart.image

/**
 * QR codes, written here rather than taken from a library: byte mode, low error correction, versions 1 to 6
 * (up to 134 bytes: a link, a Wi-Fi login). [modules] is true for dark squares, row by row.
 */
class Qr private constructor(val size: Int, val modules: BooleanArray) {
    operator fun get(x: Int, y: Int) = modules[y * size + x]

    companion object {
        /** Data codewords, error codewords per block and blocks, for level L, versions 1 to 6. */
        private val DATA = intArrayOf(19, 34, 55, 80, 108, 136)
        private val EC = intArrayOf(7, 10, 15, 20, 26, 18)
        private val BLOCKS = intArrayOf(1, 1, 1, 1, 1, 2)
        private val ALIGN = arrayOf(intArrayOf(), intArrayOf(6, 18), intArrayOf(6, 22), intArrayOf(6, 26), intArrayOf(6, 30), intArrayOf(6, 34))

        /** Null when [text] does not fit. */
        fun of(text: String): Qr? {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val v = (1..6).firstOrNull { bytes.size + 2 <= DATA[it - 1] } ?: return null
            return build(v, codewords(v, bytes))
        }

        private fun codewords(v: Int, bytes: ByteArray): IntArray {
            val capacity = DATA[v - 1]
            val bits = ArrayList<Boolean>()
            fun put(value: Int, n: Int) { for (i in n - 1 downTo 0) bits += (value shr i and 1) == 1 }
            put(0b0100, 4); put(bytes.size, 8); for (b in bytes) put(b.toInt() and 0xFF, 8)
            repeat(minOf(4, capacity * 8 - bits.size)) { bits += false }
            while (bits.size % 8 != 0) bits += false
            val data = IntArray(capacity)
            for (i in 0 until bits.size / 8) data[i] = (0 until 8).fold(0) { a, k -> a shl 1 or (if (bits[i * 8 + k]) 1 else 0) }
            for (i in bits.size / 8 until capacity) data[i] = if ((i - bits.size / 8) % 2 == 0) 0xEC else 0x11
            // Split into blocks, add error correction, and interleave.
            val n = BLOCKS[v - 1]; val per = capacity / n; val ec = EC[v - 1]
            val blocks = (0 until n).map { data.copyOfRange(it * per, (it + 1) * per) }
            val checks = blocks.map { reedSolomon(it, ec) }
            val out = ArrayList<Int>()
            for (i in 0 until per) for (b in blocks) out += b[i]
            for (i in 0 until ec) for (c in checks) out += c[i]
            return out.toIntArray()
        }

        private val EXP = IntArray(512); private val LOG = IntArray(256)
        init { var x = 1; for (i in 0 until 255) { EXP[i] = x; LOG[x] = i; x = x shl 1; if (x >= 256) x = x xor 0x11D }; for (i in 255 until 512) EXP[i] = EXP[i - 255] }
        private fun mul(a: Int, b: Int) = if (a == 0 || b == 0) 0 else EXP[LOG[a] + LOG[b]]

        internal fun reedSolomon(data: IntArray, n: Int): IntArray {
            var gen = intArrayOf(1)
            for (i in 0 until n) { val next = IntArray(gen.size + 1); for (j in gen.indices) { next[j] = next[j] xor gen[j]; next[j + 1] = next[j + 1] xor mul(gen[j], EXP[i]) }; gen = next }
            val rest = IntArray(n)
            for (d in data) {
                val f = d xor rest[0]
                for (j in 0 until n - 1) rest[j] = rest[j + 1] xor mul(gen[j + 1], f)
                rest[n - 1] = mul(gen[n], f)
            }
            return rest
        }

        private fun build(v: Int, words: IntArray): Qr {
            val size = 17 + 4 * v
            val dark = BooleanArray(size * size); val fixed = BooleanArray(size * size)
            fun set(x: Int, y: Int, on: Boolean) { dark[y * size + x] = on; fixed[y * size + x] = true }
            for (i in 0 until size) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
            for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4))
                for (dy in -4..4) for (dx in -4..4) {
                    val x = cx + dx; val y = cy + dy
                    if (x in 0 until size && y in 0 until size) { val d = maxOf(Math.abs(dx), Math.abs(dy)); set(x, y, d != 2 && d != 4) }
                }
            val a = ALIGN[v - 1]
            for (i in a.indices) for (j in a.indices) {
                if (i == 0 && j == 0 || i == 0 && j == a.size - 1 || i == a.size - 1 && j == 0) continue
                for (dy in -2..2) for (dx in -2..2) set(a[i] + dx, a[j] + dy, maxOf(Math.abs(dx), Math.abs(dy)) != 1)
            }
            format(0, size, ::set) // reserves the places; drawn for real with the chosen mask
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) for (j in 0..1) {
                    val x = right - j; val up = (right + 1) and 2 == 0; val y = if (up) size - 1 - vert else vert
                    if (!fixed[y * size + x] && i < words.size * 8) { dark[y * size + x] = words[i ushr 3] shr (7 - (i and 7)) and 1 == 1; i++ }
                }
                right -= 2
            }
            val best = (0 until 8).minBy { m -> val t = masked(dark, fixed, size, m); format(m, size) { x, y, on -> t[y * size + x] = on }; penalty(t, size) }
            val out = masked(dark, fixed, size, best)
            format(best, size) { x, y, on -> out[y * size + x] = on }
            return Qr(size, out)
        }

        private fun masked(dark: BooleanArray, fixed: BooleanArray, size: Int, m: Int) = BooleanArray(size * size) { k ->
            val x = k % size; val y = k / size
            val flip = when (m) {
                0 -> (x + y) % 2 == 0; 1 -> y % 2 == 0; 2 -> x % 3 == 0; 3 -> (x + y) % 3 == 0
                4 -> (x / 3 + y / 2) % 2 == 0; 5 -> x * y % 2 + x * y % 3 == 0; 6 -> (x * y % 2 + x * y % 3) % 2 == 0
                else -> ((x + y) % 2 + x * y % 3) % 2 == 0
            }
            dark[k] xor (flip && !fixed[k])
        }

        private fun format(mask: Int, size: Int, set: (Int, Int, Boolean) -> Unit) {
            val data = 1 shl 3 or mask // level L
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val bits = (data shl 10 or rem) xor 0x5412
            fun bit(i: Int) = bits shr i and 1 == 1
            for (i in 0..5) set(8, i, bit(i))
            set(8, 7, bit(6)); set(8, 8, bit(7)); set(7, 8, bit(8))
            for (i in 9 until 15) set(14 - i, 8, bit(i))
            for (i in 0 until 8) set(size - 1 - i, 8, bit(i))
            for (i in 8 until 15) set(8, size - 15 + i, bit(i))
            set(8, size - 8, true)
        }

        private fun penalty(m: BooleanArray, size: Int): Int {
            var p = 0
            fun line(get: (Int) -> Boolean) {
                var run = 1
                for (i in 1 until size) { if (get(i) == get(i - 1)) run++ else { if (run >= 5) p += run - 2; run = 1 } }
                if (run >= 5) p += run - 2
                val s = (0 until size).map { if (get(it)) '1' else '0' }.joinToString("")
                p += 40 * (Regex("(?=10111010000)").findAll(s).count() + Regex("(?=00001011101)").findAll(s).count())
            }
            for (y in 0 until size) line { m[y * size + it] }
            for (x in 0 until size) line { m[it * size + x] }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = m[y * size + x]
                if (m[y * size + x + 1] == c && m[(y + 1) * size + x] == c && m[(y + 1) * size + x + 1] == c) p += 3
            }
            val darkShare = m.count { it } * 100 / m.size
            return p + 10 * (Math.abs(darkShare - 50) / 5)
        }
    }
}

/** A QR code as a picture: lit LEDs are the light squares, with a lit border round it, as big as fits. */
object QrPicture {
    fun draw(text: String, w: Int, h: Int, light: Int = 0xFFFFFF): PanelPicture? {
        val q = Qr.of(text) ?: return null
        val scale = maxOf(1, (minOf(w, h) - 4) / q.size)
        val side = q.size * scale; val x0 = (w - side) / 2; val y0 = (h - side) / 2
        val rgb = IntArray(w * h) { light }
        for (y in 0 until q.size) for (x in 0 until q.size) if (q[x, y])
            for (j in 0 until scale) for (i in 0 until scale) rgb[(y0 + y * scale + j) * w + x0 + x * scale + i] = 0
        return PanelPicture(w, h, listOf(GifEncoder.Frame(rgb, 1000)))
    }
}

object QrText {
    /** The Wi-Fi login phones understand when they scan it. */
    fun wifi(network: String, password: String): String {
        fun esc(v: String) = v.replace(Regex("""([\\;,:"])"""), "\\\\$1")
        return if (password.isEmpty()) "WIFI:T:nopass;S:${esc(network)};;" else "WIFI:T:WPA;S:${esc(network)};P:${esc(password)};;"
    }
}
