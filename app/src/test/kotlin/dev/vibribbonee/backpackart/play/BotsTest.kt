package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BotsTest {
    @Test fun reactionBotScoresWhenYouDont() {
        val g = ReactionDuel(Random(2), false, 0, bot = true)
        var t = 0L
        while (g.result() == null && t < 120_000) { t += 20; g.tick(t) }
        assertEquals(1, g.result())
    }

    @Test fun tugBotPulls() {
        val g = TugOfWar(Random(3), 0, bot = true)
        var t = 0L
        while (g.result() == null && t < 60_000) { t += 20; g.tick(t) }
        assertEquals(1, g.result())
    }

    @Test fun quickDrawBotHoldsAndLifts() {
        val g = QuickDraw(Random(4), false, 0, bot = true)
        g.input(Input.Down(0), 0)
        var t = 0L
        while (g.result() == null && t < 120_000) { t += 20; g.tick(t); if (g.feedback(0).news == News.HOLD) g.input(Input.Down(0), t) }
        assertEquals(1, g.result())
    }

    @Test fun memoryPassesOnAMiss() {
        val g = MemoryPairs(Random(5), 2)
        fun tap(i: Int) = g.input(Input.Touch(i % 4 * MemoryPairs.CELL + 2, i / 4 * MemoryPairs.CELL + 2, 0), 0)
        val a = 0; val b = g.partner(0)
        val other = (1 until 16).first { it != b && g.partner(it) != 0 && it != g.partner(b) }
        tap(a); tap(if (other == b) 1 else other) // a miss: player 1's turn now
        assertEquals(News.READY, g.feedback(1)!!.news)
        tap(a); tap(b) // player 1 finds a pair
        assertEquals(1, g.pairs[1])
        assertTrue(g.pairs[0] == 0)
    }
}

class IntroTest {
    @Test fun tiltDoesNotSkipTheRules() {
        val g = Staged(LiveGames.MAZE, Setup(), Random(1), 0)
        g.input(Input.Tilt(1f, 0f), 1000)
        assertEquals(Stage.Step.INTRO, g.stage.step)
        g.input(Input.Touch(3, 3), 1000)
        assertTrue(g.stage.step != Stage.Step.INTRO)
    }

    @Test fun aFailedBurstSendsItsLedsAgain() {
        val a = IntArray(64 * 64); val b = a.copyOf().also { it[5] = 0xFF0000 }
        val unsure = LiveDiff.unsure(a, b)
        // Back to the first picture: LED 5 may show red, so it is sent.
        assertTrue(LiveDiff.commands(unsure, a).isNotEmpty())
        assertTrue(LiveDiff.commands(a, a).isEmpty())
    }
}

class PixelGuessTest {
    private fun pics() = List(8) { k -> IntArray(64 * 64) { k * 0x101010 + it % 7 } }

    @Test fun earlyRightIsWorthMore() {
        val g = PixelGuess(Random(1), pics(), 1, 0)
        val a = g.answer
        g.input(Input.Touch(a % 2 * 32 + 5, a / 2 * 32 + 5), 100)
        assertEquals(PixelGuess.BLOCKS.size, g.points[0])
    }

    @Test fun roundsGoRoundAndEnd() {
        val g = PixelGuess(Random(2), pics(), 2, 0)
        var t = 0L
        while (g.result() == null && t < 300_000) { t += 50; g.tick(t) }
        assertTrue(g.result() != null)
        assertEquals(0, g.points.sum()) // nobody tapped
    }
}

class RallyTest {
    @Test fun theBallCrossesToTheOtherBackpack() {
        val g = Rally(Random(1), 2, 0)
        var t = 0L; var seenRight = false; var seenLeft = false
        while (t < 20_000 && !(seenLeft && seenRight)) {
            t += 20; g.tick(t)
            val right = g.backpack(1)!!.pixels.any { it == Colours.WHITE }
            val s = Screen(); g.draw(s)
            if (right) seenRight = true
            if (s.pixels.any { it == Colours.WHITE }) seenLeft = true
        }
        assertTrue(seenLeft && seenRight)
    }

    @Test fun alonePhoneBatReturnsAndSomeoneWins() {
        val g = Rally(Random(2), 1, 0)
        assertEquals(64, g.width)
        assertEquals(null, g.backpack(1))
        var t = 0L
        while (g.result() == null && t < 600_000) { t += 20; g.tick(t) }
        assertEquals(1, g.result()) // nobody moved bat 0
    }
}
