package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SignsTest {
    private fun lit(g: LiveGame, colour: Int): Int { val s = Screen(); g.draw(s); return s.pixels.count { it == colour } }

    @Test fun turnBrakeAndOff() {
        val g = Signs(Random(1), 0)
        assertTrue(lit(g, 0x500000) > 0) // the rear light glows
        g.input(Input.Button(0, Signs.LEFT), 0); g.tick(0)
        assertEquals(Signs.LEFT, g.feedback(0)!!.score)
        assertTrue(lit(g, 0xFF9000) > 0)
        // Only on the left half.
        val s = Screen(); g.draw(s); assertTrue((0 until 64 * 64).none { s.pixels[it] == 0xFF9000 && it % 64 > 34 })
        g.input(Input.Down(0), 10); assertTrue(lit(g, 0xFF0000) > 3000) // braking wins
        g.input(Input.Up(0), 20)
        g.tick(Signs.TURN_MS + 100); assertEquals(Signs.NONE, g.feedback(0)!!.score) // turns stop by themselves
        g.input(Input.Button(0, Signs.HAZARD), 0); g.input(Input.Button(0, Signs.HAZARD), 0)
        assertEquals(Signs.NONE, g.feedback(0)!!.score) // the same button again turns it off
        g.input(Input.Button(0, Signs.REVERSE), 0); g.tick(Signs.TURN_MS * 2)
        assertEquals(Signs.REVERSE, g.feedback(0)!!.score) // stays on
        assertTrue(lit(g, 0xFFFFFF) > 100)
    }

    @Test fun anEffectBecomesALoop() {
        val frames = EffectLoop.record({ r, t -> Effect.PLASMA.make(r, 0, t) }, Random(1))
        assertTrue(frames.size in 40..90)
        assertTrue(frames.all { it.rgb.size == 64 * 64 && it.delayMs == EffectLoop.FRAME_MS })
        assertTrue(frames.first().rgb.any { it != 0 })
    }
}
