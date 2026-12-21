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
    @Test fun twoPhonesHandTheBallOverTheNet() {
        val toFriend = mutableListOf<String>(); val toHost = mutableListOf<String>()
        CourtLink.toFriend = { toFriend += it }; CourtLink.toHost = { toHost += it }
        try {
            val host = Rally(Random(4), 0, apart = true); val friend = Rally(Random(5), 0, apart = true, court = 1)
            var t = 0L; var friendHad = false
            while (host.result() == null && t < 600_000) {
                t += 20; host.tick(t); friend.tick(t)
                toFriend.toList().also { toFriend.clear() }.forEach(friend::heard)
                toHost.toList().also { toHost.clear() }.forEach { host.input(Input.Court(it), t) }
                if (friend.here) friendHad = true
                assertTrue(!(host.here && friend.here)) // one ball, on one phone
            }
            toFriend.forEach(friend::heard) // the last point
            assertTrue(friendHad)
            assertEquals(host.score.toList(), friend.score.toList())
            assertTrue(host.result() != null) // nobody moves a bat: the misses add up
        } finally { CourtLink.toFriend = null; CourtLink.toHost = null }
    }

    @Test fun alonePhoneBatReturnsAndSomeoneWins() {
        val g = Rally(Random(2), 0, vsPhone = true)
        assertEquals(64, g.width)
        assertEquals(null, g.backpack(1))
        var t = 0L
        while (g.result() == null && t < 600_000) { t += 20; g.tick(t) }
        assertEquals(1, g.result()) // nobody moved bat 0
    }

    @Test fun twoOnOnePhoneEachMoveTheirOwnBat() {
        val g = Rally(Random(2), 0)
        assertEquals(64, g.width)
        g.input(Input.Touch(0, 10, 0), 0); g.input(Input.Touch(63, 50, 1), 0)
        var t = 0L
        repeat(50) { t += 20; g.tick(t) }
        assertEquals(10f, g.bat[0], 0.5f); assertEquals(50f, g.bat[1], 0.5f)
        // Both follow the ball: it stays in play for a good while.
        while (t < 20_000) { t += 20; for (p in 0..1) g.input(Input.Touch(0, (g.y + 1).toInt().coerceIn(0, 63), p), t); g.tick(t) }
        assertEquals(0, g.score.sum())
        // Left alone, the misses add up to a winner; nothing waits for another phone.
        for (p in 0..1) g.input(Input.Touch(0, 0, p), t)
        while (g.result() == null && t < 900_000) { t += 20; g.tick(t) }
        assertTrue(g.result() != null)
    }

    @Test fun againstThePhoneTheOtherBatIsItsOwn() {
        val g = Rally(Random(2), 0, vsPhone = true)
        g.input(Input.Touch(63, 0, 1), 0)
        g.tick(20); g.tick(40)
        assertEquals(32f, g.bat[1], 2f)
    }
}

class StarSwarmTest {
    @Test fun shotsHitAndStillShipLosesInTheEnd() {
        val g = StarSwarm(Random(3), 0)
        var t = 0L
        while (g.result() == null && t < 600_000) { t += 20; g.tick(t) }
        assertTrue(g.score > 0) // the ship fires by itself
        assertEquals(-1, g.result())
    }
}

class HotColdTest {
    private val pic = List(1) { IntArray(64 * 64) { 0xFFFFFF } }

    @Test fun clearerWhenCloseAndFoundAfterAMoment() {
        val g = HotCold(Random(1), pic, false, 0)
        g.input(Input.Near(0.2f), 0); g.tick(10)
        val far = Screen().also(g::draw).pixels[0] and 0xFF
        g.input(Input.Near(0.95f), 100); g.tick(200)
        val near = Screen().also(g::draw).pixels[0] and 0xFF
        assertTrue(near > far)
        assertEquals(null, g.result())
        g.tick(1700)
        assertEquals(-1, g.result())
    }

    @Test fun darkKeepsTheBackpackDark() {
        val g = HotCold(Random(1), pic, true, 0)
        g.input(Input.Near(0.8f), 0); g.tick(10)
        assertTrue(Screen().also(g::draw).pixels.all { it == 0 })
        assertTrue(g.phone().pixels[0] != 0)
    }
}
