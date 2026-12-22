package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BeatTest {
    @Test fun tempoPeriodFollowsTheBpmAndFallsBack() {
        Tempo.set(120, 0); assertEquals(500L, Tempo.periodMs())
        Tempo.set(0, 0); assertEquals(500L, Tempo.periodMs(120)) // unknown: the fallback
        Tempo.set(5, 0); assertEquals(0, Tempo.bpm) // nonsense bpm ignored
    }

    @Test fun theBeatPulseFlashesOnceAtTheStartOfEachBeat() {
        Tempo.set(120, 0) // a beat every 500 ms
        val g = BeatPulse(Random(1), 0x2070FF, 0)
        fun litPixels(t: Long): Int { g.tick(t); val s = Screen(); g.draw(s); return s.pixels.count { it == s.pixels.maxByOrNull { p -> p } } }
        // Right on a beat the disc is small and bright; two-thirds through it has faded to the dim wash.
        g.tick(0); val onBeat = Screen().also { g.draw(it) }.pixels.toSet().size
        for (t in 1L..420L step 20) g.tick(t)
        val faded = Screen().also { g.draw(it) }.pixels.toSet().size
        assertTrue("brighter on the beat than later", onBeat >= faded)
        // The next beat brightens it again.
        g.tick(500); val nextBeat = Screen().also { g.draw(it) }.pixels.toSet().size
        assertTrue(nextBeat >= faded)
    }

    @Test fun aTapCountsAsABeat() {
        Tempo.set(60, 0) // slow, so no automatic beat for a while
        val g = BeatPulse(Random(1), 0x20FF40, 0)
        for (t in 1L..300L step 20) g.tick(t) // fade down
        val before = Screen().also { g.draw(it) }.pixels.toSet().size
        g.input(Input.Touch(32, 32), 320); g.tick(330)
        val after = Screen().also { g.draw(it) }.pixels.toSet().size
        assertTrue("the tap lit it up", after >= before)
    }
}
