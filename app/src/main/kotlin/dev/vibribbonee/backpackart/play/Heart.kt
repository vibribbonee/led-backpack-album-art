package dev.vibribbonee.backpackart.play

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random

/** The wearer's pulse, from a watch or strap ([dev.vibribbonee.backpackart.ble.HeartWatch]). [bpm] is 0 when not known. */
object Heart {
    private val _bpm = MutableStateFlow(0)
    val bpm: StateFlow<Int> = _bpm
    /** How many things want the watch connected: the Heart light while it shows or is open. */
    val wanted = MutableStateFlow(0)

    fun set(bpm: Int) { _bpm.value = if (bpm in 25..250) bpm else 0 }
    fun clear() { _bpm.value = 0 }

    /** Beats a minute in a Heart Rate Measurement (Bluetooth 0x2A37): 8 bits, or 16 when the first flag says so. */
    fun measured(v: ByteArray): Int? {
        if (v.size < 2) return null
        val wide = v[0].toInt() and 1 != 0
        if (wide && v.size < 3) return null
        return if (wide) (v[1].toInt() and 255) or ((v[2].toInt() and 255) shl 8) else v[1].toInt() and 255
    }
}

/**
 * A heart that beats with the wearer's pulse ([Heart]), the number under it. With no watch it beats calmly at
 * [RESTING] and shows no number. A tap makes it beat.
 */
internal class HeartBeat(random: Random, private val colour: Int, now: Long) : LiveGame(random) {
    private var next = now
    private var beatAt = -10_000L
    private var now = now

    override fun input(e: Input, now: Long) { if (e is Input.Touch || e is Input.Down) beatAt = now }
    override fun tick(now: Long) {
        this.now = now
        if (now >= next) { beatAt = now; next = now + 60_000L / (Heart.bpm.value.takeIf { it > 0 } ?: RESTING) }
    }

    // A lub-dub: big at once, then a smaller second beat.
    private fun swell(): Float {
        val t = now - beatAt
        return when {
            t < 0 -> 0f
            t < 120 -> 1f - t / 120f * 0.6f
            t < 200 -> 0.4f + (t - 120) / 80f * 0.3f
            t < 450 -> 0.7f * (1f - (t - 200) / 250f)
            else -> 0f
        }
    }

    private val ramp = shades(colour, 6)

    override fun draw(s: Screen) {
        val bpm = Heart.bpm.value
        val sw = swell()
        val size = 14f + sw * 4f
        val cy = if (bpm > 0) 26f else 30f
        val shade = ramp[(3 + (sw * 2.5f).toInt()).coerceIn(0, 5)]
        for (y in 0 until 64) for (x in 0 until 64) if (inside((x - 31.5f) / size, -(y - cy) / size)) s.set(x, y, shade)
        if (bpm > 0) s.centred("$bpm", 54, ramp[4])
    }

    companion object {
        const val RESTING = 64

        /** Two round lobes over a point, about 2 wide and 2 high around the middle. */
        fun inside(x: Float, y: Float): Boolean {
            for (cx in floatArrayOf(-0.5f, 0.5f)) if ((x - cx) * (x - cx) + (y - 0.3f) * (y - 0.3f) <= 0.27f) return true
            return y in -1f..0.35f && kotlin.math.abs(x) <= 0.98f * (y + 1) / 1.35f
        }
    }
}
