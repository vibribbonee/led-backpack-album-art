package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * Conway's Game of Life, worked out live on the phone, [scale] LEDs per cell side, with the edges wrapping round. It never
 * loops: when it settles into a still or repeating picture, or nearly dies out, new life is sown somewhere. A tap on
 * the phone's copy sows life where you tap.
 */
class Life(random: Random, private val colour: Int, now: Long, /** LEDs per cell side: 1, 2 or 4. */ val scale: Int = 1) : LiveGame(random) {
    val w = 64 / scale.coerceIn(1, 4); val h = 64 / scale.coerceIn(1, 4)
    var cells = BooleanArray(w * h) { random.nextInt(100) < 28 }; private set
    private var dying = BooleanArray(w * h)
    private var next = now + STEP_MS
    private val seen = ArrayDeque<Int>()
    var generation = 0; private set
    var sown = 0; private set
    private val phoneScreen = Screen()

    override fun tick(now: Long) {
        while (now >= next) { step(); next += STEP_MS; if (now - next > 1000) next = now }
    }

    fun step() {
        val out = evolve(cells, w, h)
        dying = BooleanArray(w * h) { cells[it] && !out[it] }
        cells = out; generation++
        // Still, blinking or nearly empty for a while: sow something new.
        val picture = cells.contentHashCode()
        val stuck = picture in seen
        seen.addLast(picture); if (seen.size > MEMORY) seen.removeFirst()
        if (stuck || cells.count { it } < w * h / 60) { sow(random.nextInt(w), random.nextInt(h), 10 / scale.coerceIn(1, 4) + 2); seen.clear() }
    }

    /** A patch of random life round [cx], [cy]. */
    fun sow(cx: Int, cy: Int, r: Int) {
        for (dy in -r..r) for (dx in -r..r) if (dx * dx + dy * dy <= r * r && random.nextInt(100) < 40) cells[(cy + dy + h) % h * w + (cx + dx + w) % w] = true
        sown++
    }

    override fun input(e: Input, now: Long) { if (e is Input.Touch) sow(e.x / (64 / w), e.y / (64 / h), maxOf(2, 4 / scale.coerceIn(1, 4))) }

    override fun draw(s: Screen) {
        val trail = dim(colour)
        val k = 64 / w
        for (i in cells.indices) { val c = if (cells[i]) colour else if (dying[i]) trail else 0; if (c != 0) s.fill(i % w * k, i / w * k, k, k, c) }
    }

    override fun phone(): Screen { phoneScreen.clear(); draw(phoneScreen); return phoneScreen }

    private fun dim(c: Int) = (c shr 16 and 255) / 5 shl 16 or ((c shr 8 and 255) / 5 shl 8) or ((c and 255) / 5)

    companion object {
        /** One generation: alive with three neighbours, or two if it was alive already. */
        fun evolve(cells: BooleanArray, w: Int = W, h: Int = H): BooleanArray {
            val out = BooleanArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                var n = 0
                for (dy in -1..1) for (dx in -1..1) if ((dx != 0 || dy != 0) && cells[(y + dy + h) % h * w + (x + dx + w) % w]) n++
                out[y * w + x] = n == 3 || n == 2 && cells[y * w + x]
            }
            return out
        }
        const val W = 64; const val H = 64; const val STEP_MS = 140L; const val MEMORY = 24 }
}
