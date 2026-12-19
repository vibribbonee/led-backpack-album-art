package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EffectsTest {
    private fun run(g: LiveGame, ms: Long, every: (Long) -> Unit = {}): Screen {
        var t = 0L; val s = Screen()
        while (t < ms) { t += 70; every(t); g.tick(t) }
        g.draw(s); return s
    }

    @Test fun everyEffectMovesAndKeepsToFewColours() {
        for (e in Effect.entries) {
            val g = e.make(Random(1), 0x2070FF, 0)
            val a = run(g, 3000).pixels.copyOf()
            var t = 3000L; repeat(10) { t += 70; g.tick(t) }
            val b = Screen().also { g.draw(it) }.pixels
            assertTrue("$e moves", !a.contentEquals(b) || e == Effect.LIQUID)
            assertTrue("$e keeps to a few colours", b.toSet().size <= 9)
            assertTrue("$e is not dark", b.any { it != 0 })
        }
    }

    @Test fun liquidRunsDownhill() {
        val g = Liquid(Random(1), 0x2070FF, 0)
        g.input(Input.Tilt(9f, 0f), 0) // phone tipped so down is to the left
        run(g, 6000)
        val left = (0 until 4096).count { g.water[it] && it % 64 < 32 }; val right = (0 until 4096).count { g.water[it] && it % 64 >= 32 }
        assertTrue("$left vs $right", left > right * 2)
        assertTrue("none lost", g.water.count { it } == 64 * 30)
    }

    @Test fun tapsDoSomething() {
        val calm = Starfield(Random(2), 0); val tapped = Starfield(Random(2), 0)
        tapped.input(Input.Touch(10, 10), 0)
        assertTrue(!run(calm, 700).pixels.contentEquals(run(tapped, 700).pixels))
    }
}
