package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LightCyclesTest {
    @Test fun theWallIsDrawnAndNotRiddenOn() {
        val g = LightCycles(Random(1), 2, 2, 0)
        val s = Screen(); g.draw(s)
        assertNotEquals(0, s.pixels[0]); assertNotEquals(0, s.pixels[64 + 1]) // both rings of the wall
        // Red rides right into the far wall and is out: blue takes the round.
        var t = 1500L
        while (g.score.sum() == 0 && t < 20_000) { g.input(Input.Button(1, 1), t); g.tick(t); t += LightCycles.STEP_MS }
        assertTrue(g.score.sum() == 1)
    }

    @Test fun backwardsIsNotATurn() {
        val g = LightCycles(Random(1), 2, 2, 0)
        g.input(Input.Button(0, 2), 0) // red goes right; left would be into its own wall
        var t = 1500L
        repeat(5) { g.tick(t); t += LightCycles.STEP_MS }
        assertEquals(0, g.score.sum())
    }

    @Test fun fourRidersAndThePhoneRidesWell() {
        val g = LightCycles(Random(3), 4, 1, 0)
        assertEquals(4, g.riders)
        var t = 1500L
        // The phone's three riders outlast a player who does nothing for a few rounds.
        while (g.result() == null && t < 600_000) { g.tick(t); t += LightCycles.STEP_MS }
        assertTrue(g.result() != null && g.result() != 0)
        assertEquals(null, g.feedback(4))
    }
}
