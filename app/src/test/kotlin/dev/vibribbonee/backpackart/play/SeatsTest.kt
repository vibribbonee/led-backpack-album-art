package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class SeatsTest {
    @Test fun withFourAnEarlyTapCostsYourOwnPoint() {
        val g = ReactionDuel(Random(1), tricky = false, now = 0, players = 4)
        g.input(Input.Down(3), 100)
        assertEquals("nobody below zero", listOf(0, 0, 0, 0), g.score.toList())
    }

    @Test fun quickDrawWaitsForEveryThumb() {
        val g = QuickDraw(Random(1), tricky = false, now = 0, players = 3)
        g.input(Input.Down(0), 0); g.input(Input.Down(1), 0); g.tick(10)
        g.input(Input.Up(1), 20)
        assertEquals("not started without the third thumb", listOf(0, 0, 0), g.score.toList())
    }

    @Test fun tugOfWarInTeams() {
        val g = TugOfWar(Random(1), 0, players = 4)
        g.input(Input.Down(0), 4000); g.input(Input.Down(2), 4000); g.input(Input.Down(1), 4000)
        assertEquals(-1, g.rope)
        assertEquals(g.feedback(0).score, g.feedback(2).score)
    }

    @Test fun cornersGetTheirNews() {
        val s = Staged(LiveGames.REACTION, Setup(intro = false, seats = 4), Random(1), 0)
        for (t in 0L..6000L step 70) s.tick(t)
        assertEquals(true, s.feedback(3) != null)
        assertEquals(null, Staged(LiveGames.REACTION, Setup(intro = false), Random(1), 0).feedback(3))
    }
}
