package dev.vibribbonee.backpackart.image

import kotlin.math.abs

/** Takes a short stretch out of a long looping animation, so that the stretch loops well too. */
internal object LoopFinder {
    private const val BLEND = 6

    /** @return [min] to [max] frames. All of them when there are no more than [max]. */
    fun shorten(frames: List<GifEncoder.Frame>, min: Int, max: Int): List<GifEncoder.Frame> {
        val n = frames.size
        if (n <= max || min < BLEND * 2) return frames
        fun at(i: Int) = frames[i.mod(n)].rgb
        val moves = IntArray(n) { difference(at(it), at(it + 1)) }
        val usual = moves.sorted()[n / 2].coerceAtLeast(1)
        // When the whole thing loops, a stretch may run past the end and on from the start.
        val loops = moves[n - 1] <= usual * 2
        val total = moves.sumOf { it.toLong() }

        var best = BLEND.coerceAtMost(n - max) to max; var lowest = Float.MAX_VALUE
        for (length in min..max) for (start in if (loops) 0 until n else BLEND until n - length - 1) {
            // A stretch where little happens joins up well, but is dull.
            var motion = 0L
            for (i in 0 until length) motion += moves[(start + i) % n]
            if (motion * n < total * length / 2) continue
            // Two frames in a row, so that the movement carries on in the same direction.
            val jump = (difference(at(start), at(start + length)) + difference(at(start + 1), at(start + length + 1))) / 2f
            // Slightly in favour of longer ones.
            val score = jump * (1f + 0.3f * (max - length) / (max - min + 1))
            if (score < lowest) { lowest = score; best = start to length }
        }
        val (start, length) = best
        val jumps = difference(at(start), at(start + length)) > usual * 3 / 2
        return List(length) { i ->
            val f = frames[(start + i) % n]
            val late = i - (length - BLEND)
            // Fade into what comes just before the start.
            if (!jumps || late < 0) f else GifEncoder.Frame(mix(f.rgb, at(start - BLEND + late), (late + 1f) / (BLEND + 1)), f.delayMs)
        }
    }

    /** A sample of the pixels is plenty to compare by. */
    private fun difference(a: IntArray, b: IntArray): Int {
        var sum = 0
        for (i in a.indices step 11) {
            val p = a[i]; val q = b[i]
            sum += abs((p shr 16 and 255) - (q shr 16 and 255)) + abs((p shr 8 and 255) - (q shr 8 and 255)) + abs((p and 255) - (q and 255))
        }
        return sum
    }

    private fun mix(a: IntArray, b: IntArray, part: Float) = IntArray(a.size) { i ->
        var out = 0
        for (s in intArrayOf(16, 8, 0)) {
            val p = a[i] shr s and 255; val q = b[i] shr s and 255
            out = out or ((p + (q - p) * part).toInt() shl s)
        }
        out
    }
}
