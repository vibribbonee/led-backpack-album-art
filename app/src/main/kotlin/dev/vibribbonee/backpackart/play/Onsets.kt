package dev.vibribbonee.backpackart.play

/**
 * Hears beats in the phone's microphone: a beat is a jump in low-pitched loudness well above the recent average.
 * The gaps between beats give the tempo. Nothing is kept: each block of sound is looked at and dropped.
 */
class Onsets(rate: Int) {
    // A one-pole low-pass at about 150 Hz: kicks and bass, not voices or hi-hats.
    private val k = (2 * Math.PI * 150 / rate).toFloat().coerceAtMost(1f)
    private var low = 0f
    private var average = 0f
    private var last = Long.MIN_VALUE
    private val gaps = ArrayDeque<Long>()

    /** Looks at [n] samples heard at [nowMs]; true when they hold a beat. */
    fun feed(samples: ShortArray, n: Int, nowMs: Long): Boolean {
        if (n <= 0) return false
        var sum = 0.0
        for (i in 0 until n) { low += (samples[i] - low) * k; sum += low * low }
        val energy = (sum / n).toFloat()
        val beat = energy > average * JUMP && energy > FLOOR && (last == Long.MIN_VALUE || nowMs - last >= MIN_GAP_MS)
        // The average follows slowly, so a loud song does not beat on every block.
        average = if (average == 0f) energy else average * 0.9f + energy * 0.1f
        if (beat) {
            if (last != Long.MIN_VALUE) { val g = nowMs - last; if (g < MAX_GAP_MS) { gaps += g; if (gaps.size > GAPS) gaps.removeFirst() } else gaps.clear() }
            last = nowMs
        }
        return beat
    }

    /** Beats a minute from the last few gaps, between 70 and 180 (halved or doubled into it); 0 before there are enough. */
    fun bpm(): Int {
        if (gaps.size < 3) return 0
        val gap = gaps.sorted()[gaps.size / 2]
        var b = 60_000.0 / gap
        while (b < 70) b *= 2
        while (b > 180) b /= 2
        return b.toInt()
    }

    private companion object {
        const val JUMP = 1.6f
        /** Quieter than this is the room, not music. */
        const val FLOOR = 40_000f
        const val MIN_GAP_MS = 280L
        const val MAX_GAP_MS = 2000L
        const val GAPS = 8
    }
}
