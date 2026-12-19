package dev.vibribbonee.backpackart.image

import androidx.annotation.StringRes
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Moving light, drawn here as a short loop, so the display plays it without the phone. Each ends where it starts. */
enum class Pattern(@StringRes private val res: Int, val takesColour: Boolean) {
    RAINBOW(R.string.pattern_rainbow, false), PLASMA(R.string.pattern_plasma, false), BREATHE(R.string.pattern_breathe, true), RINGS(R.string.pattern_rings, true),
    STARS(R.string.pattern_stars, true), RAIN(R.string.pattern_rain, true), FIRE(R.string.pattern_fire, false), BARS(R.string.pattern_equaliser, false), LIFE(R.string.pattern_life, true);

    val title get() = tr(res)

    fun draw(rgb: Int, width: Int, height: Int): PanelPicture = if (this == LIFE) life(rgb, width, height) else PanelPicture(width, height, (0 until FRAMES).map { i ->
        GifEncoder.Frame(frame(i / FRAMES.toFloat(), rgb, width, height), STEP_MS)
    })

    /** @param t 0 to 1 through the loop */
    private fun frame(t: Float, rgb: Int, w: Int, h: Int): IntArray {
        val px = IntArray(w * h)
        fun each(colour: (Int, Int) -> Int) { for (y in 0 until h) for (x in 0 until w) px[y * w + x] = colour(x, y) }
        when (this) {
            LIFE -> {} // drawn by life(), generation by generation
            RAINBOW -> each { x, y -> hue(steps((x + y) / (w + h).toFloat() + t, 20)) }
            PLASMA -> each { x, y ->
                val a = wave(x / w.toFloat() + t) + wave(y / h.toFloat() - t) + wave((x + y) / (w + h).toFloat() * 1.5f + t)
                hue(steps(a / 6 + t, 16))
            }
            BREATHE -> ((1 - wave(t + 0.25f)) / 2).let { l -> val c = dim(rgb, 0.04f + 0.96f * l * l); each { _, _ -> c } }
            RINGS -> each { x, y ->
                val d = hypot(x - (w - 1) / 2f, y - (h - 1) / 2f) / (minOf(w, h) / 2f)
                dim(rgb, steps(((1 + wave(d * 2 - t)) / 2).let { it * it * it }, 8))
            }
            STARS -> Random(7).let { r ->
                repeat(w * h / 45) {
                    val at = r.nextInt(w * h); val own = r.nextFloat()
                    px[at] = dim(if (r.nextInt(3) == 0) 0xFFFFFF else rgb, steps(((1 + wave(t + own)) / 2).let { it * it * it }, 8))
                }
            }
            RAIN -> Random(3).let { r ->
                for (x in 0 until w step 2) {
                    val start = r.nextFloat(); val length = h / 6 + r.nextInt(h / 6 + 1); val times = 1 + r.nextInt(2)
                    val head = ((start + t * times) * (h + length)).roundToInt() % (h + length)
                    for (i in 0 until length) if (head - i in 0 until h) px[(head - i) * w + x] = dim(rgb, steps(1 - i / length.toFloat(), 6))
                }
            }
            FIRE -> each { x, y ->
                val up = 1 - (y + 1) / h.toFloat(); val c = x / w.toFloat()
                // Sums of waves that each run a whole number of times per loop.
                val tongue = 0.5f + 0.13f * wave(c * 2 + t) + 0.11f * wave(c * 5 - 2 * t) + 0.08f * wave(c * 9 + 3 * t + up)
                flame(steps(1 - up / tongue, 12))
            }
            BARS -> {
                val n = 8; val wide = w / n
                for (b in 0 until n) {
                    val l = (0.5f + 0.25f * wave(t * (1 + b % 3) + b * 0.37f) + 0.2f * wave(t * (2 + b % 4) + b * 0.61f)).coerceIn(0.05f, 1f)
                    val lit = (l * 16).roundToInt()
                    for (s in 0 until lit) for (y in 0 until maxOf(1, h / 16 - 1)) for (x in 0 until wide - 1) {
                        val row = h - 1 - s * h / 16 - y
                        if (row >= 0) px[row * w + b * wide + x] = if (s < 9) 0x10D040 else if (s < 13) 0xFFC000 else 0xFF2020
                    }
                }
            }
        }
        return px
    }

    /**
     * Conway's Game of Life on a field that wraps at the edges, from a random start, in cells of 2×2 LEDs (which keeps
     * it small enough to show without saving). Live cells in [rgb], cells that just died fade out. It fades in at the
     * start and out at the end, so the loop back to the start does not jump.
     */
    private fun life(rgb: Int, w: Int, h: Int): PanelPicture {
        val cw = w / 2; val ch = h / 2
        val r = Random(System.nanoTime())
        var cells = BooleanArray(cw * ch) { r.nextInt(100) < 30 }
        val age = IntArray(cw * ch) { 9 } // generations since a cell was last alive
        val frames = ArrayList<GifEncoder.Frame>(LIFE_FRAMES)
        for (f in 0 until LIFE_FRAMES) {
            for (i in cells.indices) age[i] = if (cells[i]) 0 else age[i] + 1
            val fade = minOf(1f, (f + 1) / 6f, (LIFE_FRAMES - f) / 6f)
            val shades = intArrayOf(dim(rgb, fade), dim(rgb, 0.25f * fade))
            frames += GifEncoder.Frame(IntArray(w * h) { i -> age[(i / w / 2).coerceAtMost(ch - 1) * cw + (i % w / 2).coerceAtMost(cw - 1)].let { if (it < 2) shades[it] else 0 } }, LIFE_STEP_MS)
            val next = BooleanArray(cw * ch)
            for (y in 0 until ch) for (x in 0 until cw) {
                var n = 0
                for (dy in -1..1) for (dx in -1..1) if ((dx != 0 || dy != 0) && cells[(y + dy + ch) % ch * cw + (x + dx + cw) % cw]) n++
                next[y * cw + x] = n == 3 || n == 2 && cells[y * cw + x]
            }
            cells = next
        }
        return PanelPicture(w, h, frames)
    }

    companion object {
        private const val FRAMES = 20
        private const val STEP_MS = 100
        private const val LIFE_FRAMES = 30 // more does not fit in a preview
        private const val LIFE_STEP_MS = 150

        /** One turn per 1. */
        private fun wave(turns: Float) = sin(turns * 2 * PI).toFloat()
        // Fewer different colours make a much smaller file.
        private fun steps(v: Float, n: Int) = (v * n).roundToInt() / n.toFloat()
        internal fun dim(rgb: Int, by: Float): Int = by.coerceIn(0f, 1f).let { b ->
            ((rgb shr 16 and 255) * b).toInt() shl 16 or (((rgb shr 8 and 255) * b).toInt() shl 8) or ((rgb and 255) * b).toInt()
        }
        /** Full colours round the wheel, once per 1. */
        internal fun hue(turns: Float): Int {
            val h = ((turns % 1 + 1) % 1) * 6
            fun part(at: Float) = (abs((h - at + 6) % 6 - 3) - 1).coerceIn(0f, 1f)
            return (part(0f) * 255).toInt() shl 16 or ((part(2f) * 255).toInt() shl 8) or (part(4f) * 255).toInt()
        }
        private fun flame(v: Float): Int = v.coerceIn(0f, 1f).let { f ->
            ((f * 3).coerceAtMost(1f) * 255).toInt() shl 16 or (((f * 2.2f - 0.6f).coerceIn(0f, 1f) * 210).toInt() shl 8) or ((f * 4 - 3).coerceIn(0f, 1f) * 120).toInt()
        }
    }
}
