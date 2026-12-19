package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * Conway's Game of Life, worked out live on the phone, one LED per cell, with the edges wrapping round. It never
 * loops: when it settles into a still or repeating picture, or nearly dies out, new life is sown somewhere. A tap on
 * the phone's copy sows life where you tap.
 */
class Life(random: Random, private val colour: Int, now: Long) : LiveGame(random) {
    var cells = BooleanArray(W * H) { random.nextInt(100) < 28 }; private set
    private var dying = BooleanArray(W * H)
    private var next = now + STEP_MS
    private val seen = ArrayDeque<Int>()
    var generation = 0; private set
    var sown = 0; private set
    private val phoneScreen = Screen()

    override fun tick(now: Long) {
        while (now >= next) { step(); next += STEP_MS; if (now - next > 1000) next = now }
    }

    fun step() {
        val out = evolve(cells)
        dying = BooleanArray(W * H) { cells[it] && !out[it] }
        cells = out; generation++
        // Still, blinking or nearly empty for a while: sow something new.
        val h = cells.contentHashCode()
        val stuck = h in seen
        seen.addLast(h); if (seen.size > MEMORY) seen.removeFirst()
        if (stuck || cells.count { it } < W * H / 60) { sow(random.nextInt(W), random.nextInt(H), 10); seen.clear() }
    }

    /** A patch of random life round [cx], [cy]. */
    fun sow(cx: Int, cy: Int, r: Int) {
        for (dy in -r..r) for (dx in -r..r) if (dx * dx + dy * dy <= r * r && random.nextInt(100) < 40) cells[(cy + dy + H) % H * W + (cx + dx + W) % W] = true
        sown++
    }

    override fun input(e: Input, now: Long) { if (e is Input.Touch) sow(e.x, e.y, 4) }

    override fun draw(s: Screen) {
        val trail = dim(colour)
        for (i in cells.indices) s.pixels[i] = if (cells[i]) colour else if (dying[i]) trail else 0
    }

    override fun phone(): Screen { phoneScreen.clear(); draw(phoneScreen); return phoneScreen }

    private fun dim(c: Int) = (c shr 16 and 255) / 5 shl 16 or ((c shr 8 and 255) / 5 shl 8) or ((c and 255) / 5)

    companion object {
        /** One generation: alive with three neighbours, or two if it was alive already. */
        fun evolve(cells: BooleanArray): BooleanArray {
            val out = BooleanArray(W * H)
            for (y in 0 until H) for (x in 0 until W) {
                var n = 0
                for (dy in -1..1) for (dx in -1..1) if ((dx != 0 || dy != 0) && cells[(y + dy + H) % H * W + (x + dx + W) % W]) n++
                out[y * W + x] = n == 3 || n == 2 && cells[y * W + x]
            }
            return out
        }
        const val W = 64; const val H = 64; const val STEP_MS = 140L; const val MEMORY = 24 }
}
