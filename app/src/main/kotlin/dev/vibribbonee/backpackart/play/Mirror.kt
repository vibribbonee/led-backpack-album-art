package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/** The newest picture of another phone's game, for [Mirror] to show; set by whoever receives it. */
object MirrorSource {
    @Volatile var frame: IntArray? = null
    /** This phone's own half of a game across backpacks, run here instead of showing [frame]. */
    @Volatile var local: LiveGame? = null
}

/** Shows on this phone's backpack what another phone's backpack shows: two backpacks, one game. */
class Mirror(random: Random) : LiveGame(random) {
    override fun input(e: Input, now: Long) {}
    override fun draw(s: Screen) {
        val g = MirrorSource.local
        if (g != null) synchronized(g) { g.draw(s) } else MirrorSource.frame?.takeIf { it.size == s.pixels.size }?.copyInto(s.pixels)
    }
}
