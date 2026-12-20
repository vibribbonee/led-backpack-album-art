package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BeatChairsTest {
    @Test fun rhythmScoresOnTheLine() {
        val g = RhythmTaps(Random(1), 0, 2)
        val n = g.notes.first()
        g.tick(n); g.input(Input.Down(0), n)            // right on it
        g.input(Input.Down(1), n + 400)                  // nowhere near
        assertEquals(3, g.score[0]); assertEquals(0, g.score[1])
        assertNull(g.result())
        g.tick(RhythmTaps.GAME_MS); assertEquals(0, g.result())
        val s = Screen(); g.draw(s)
    }

    @Test fun chairsPutOutTheOneStanding() {
        val g = MusicalChairs(Random(2), 3, 0)
        var t = 0L
        while (g.playing) { t += 100; g.tick(t) }
        // Two chairs for three: players 0 and 1 sit, 2 stands.
        val lit = (0 until 9).filter { c -> val s = Screen(); g.draw(s); s.pixels[(c / 3 * 21 + 10) * 64 + c % 3 * 21 + 10] != 0x100808 }
        assertEquals(2, lit.size)
        lit.forEachIndexed { p, c -> g.input(Input.Touch(c % 3 * 21 + 10, c / 3 * 21 + 10, p), t) }
        g.tick(t + 10); g.tick(t + 2000)
        assertEquals(2, g.feedback(0)!!.score)
        assertEquals(News.LOST, g.feedback(2)!!.news)
    }

    @Test fun tappingWhileItPlaysIsOut() {
        val g = MusicalChairs(Random(3), 2, 0)
        g.tick(100); assertTrue(g.playing)
        g.input(Input.Touch(10, 10, 1), 100)
        assertEquals(News.LOST, g.feedback(1)!!.news)
    }
}
