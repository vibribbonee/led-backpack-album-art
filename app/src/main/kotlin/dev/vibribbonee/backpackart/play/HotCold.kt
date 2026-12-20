package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.image.Rgb
import kotlin.random.Random

/**
 * Find the hidden backpack by its Bluetooth signal: a picture fades in as the phone comes closer and out as it goes
 * away, on the phone and on the backpack. Close enough for a moment: found. [dark] keeps the backpack dark, so only
 * the phone shows it (harder: no glow to follow).
 */
class HotCold(random: Random, pictures: List<IntArray>, private val dark: Boolean, now: Long) : LiveGame(random) {
    private val picture = pictures.firstOrNull { it.size == 64 * 64 } ?: Creatures.small(random.nextInt(Creatures.KINDS)).let { small ->
        IntArray(64 * 64) { i -> small[(i / 64 * Face.SMALL / 64) * Face.SMALL + i % 64 * Face.SMALL / 64].let { if (it < 0) 0 else it } }
    }
    /** 0 far to 1 right by it, as the phone last measured. */
    var level = 0f; private set
    private var closeSince = -1L
    private var foundAt = -1L
    private val start = now
    private var now = now

    override fun result() = if (foundAt >= 0) -1 else null
    override fun feedback(player: Int) = if (player == 0) Feedback((level * 100).toInt(), if (foundAt >= 0) News.WON else News.NONE) else null

    override fun input(e: Input, now: Long) {
        if (e !is Input.Near || foundAt >= 0) return
        level = e.level.coerceIn(0f, 1f)
        if (level >= FOUND) { if (closeSince < 0) closeSince = now } else closeSince = -1
    }

    override fun tick(now: Long) {
        this.now = now
        if (foundAt < 0 && closeSince >= 0 && now - closeSince >= HOLD_MS) foundAt = now
    }

    /** The picture at [strength]: few steps, so the backpack gets few colours at a time. */
    private fun faded(s: Screen, strength: Float) {
        val k = (strength * STEPS).toInt().coerceIn(0, STEPS) / STEPS.toFloat()
        for (i in picture.indices) s.pixels[i] = Rgb.dim(picture[i], k)
    }

    override fun phone() = Screen().also { s ->
        if (foundAt >= 0) faded(s, 1f) else faded(s, maxOf(0.08f, level))
    }

    override fun draw(s: Screen) {
        if (foundAt >= 0) {
            faded(s, 1f)
            if ((now - foundAt) / 400 % 2 == 0L) s.centred("FOUND!", 52, Colours.WHITE)
            s.centred("${(foundAt - start) / 1000}S", 4, Colours.WHITE)
            return
        }
        if (dark) s.clear() else faded(s, level)
    }

    companion object {
        const val FOUND = 0.9f
        const val HOLD_MS = 1500L
        const val STEPS = 8
    }
}
