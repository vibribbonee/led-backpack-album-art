package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.image.Chance
import dev.vibribbonee.backpackart.image.ChancePicture
import dev.vibribbonee.backpackart.image.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PartyTest {
    @Test fun leaderIsTheOneWithMostOrATie() {
        assertEquals(2, leader(intArrayOf(1, 3, 5, 0)))
        assertEquals(-1, leader(intArrayOf(4, 4, 1)))
    }

    @Test fun shootingRangeCountsHitsPerPlayer() {
        val g = ShootingRange(Random(1), 3, 0)
        g.input(Input.Aim(0.1f, 0f, 1), 10) // player 1 moves, the others stay
        assertNotEquals(16f + 32f, g.sights[1][0])
        g.birdAtSight(2); g.input(Input.Button(2, 0), 20)
        g.input(Input.Button(0, 0), 30) // nothing there
        assertEquals(listOf(0, 0, 1), g.score.toList())
        assertEquals(News.POINT, g.feedback(2)!!.news)
        g.tick(60_001)
        assertEquals(2, g.result())
        assertEquals(News.WON, g.feedback(2)!!.news); assertEquals(News.LOST, g.feedback(0)!!.news)
    }

    @Test fun shakeRaceIgnoresJigglesAndEndsAtTheTop() {
        val g = ShakeRace(Random(1), 2, 0)
        repeat(100) { g.input(Input.Shake(0, 2f), it.toLong()) }
        assertEquals(0f, g.bar[0])
        var shakes = 0
        while (g.result() == null) { g.input(Input.Shake(1, 30f), 1000L + shakes); shakes++ }
        assertEquals(1, g.result()); assertEquals(ShakeRace.FULL.toInt(), shakes) // a huge shake counts no more than a hard one
    }

    @Test fun raiseDrawOnlyCountsAfterDraw() {
        val g = RaiseDraw(Random(1), 2, 0)
        var t = 0L
        fun down() { g.input(Input.Down(0), t); g.input(Input.Down(1), t); g.tick(t) }
        down()
        g.input(Input.Up(0), t) // too early
        assertEquals(News.EARLY, g.feedback(0)!!.news)
        t += 6100; g.tick(t) // DRAW! comes within six seconds
        g.input(Input.Up(0), t) // out of the round: no point even now
        g.input(Input.Up(1), t)
        assertEquals(listOf(0, 1), g.score.toList())
        repeat(2) {
            t += 2100; g.tick(t); down()
            t += 6100; g.tick(t)
            g.input(Input.Up(1), t)
        }
        assertEquals(1, g.result())
    }

    @Test fun battleballTilesLockAtTheThirdVisit() {
        val g = Battleball(Random(1), 2, 0)
        g.roll(0, 5); g.roll(0, 6); g.roll(0, 5); g.roll(0, 6); g.roll(0, 5)
        assertEquals(3, g.level[5])
        g.roll(1, 5)
        assertEquals(0, g.owner[5]) // locked
        g.roll(1, 6)
        assertEquals(1, g.owner[6]); assertEquals(1, g.level[6])
        g.roll(1, 6) // still on it: no change
        assertEquals(1, g.level[6])
    }

    @Test fun battleballBallsRollWithTilt() {
        val g = Battleball(Random(1), 2, 0)
        g.input(Input.Tilt(-9f, 0f, 0), 0) // tilted right
        var t = 0L
        repeat(40) { t += 70; g.tick(t) }
        assertTrue(g.balls[0][0] > 10f)
        assertTrue(g.tiles(0) > 2)
        assertNull(g.result())
        g.tick(90_001); assertEquals(0, g.result())
    }

    @Test fun partyGamesPlayAloneToo() {
        for (game in LiveGames.entries.filter { it.party }) {
            val g = game.make(Random(2), Setup(intro = false), 0)
            g.tick(100); g.draw(Screen())
        }
    }

    @Test fun chanceEndsOnItsAnswerAndHoldsIt() {
        for (k in Chance.entries) {
            val o = ChancePicture.roll(k, Random(3))
            assertTrue(o.picture.frames.size > 3)
            assertTrue(o.picture.frames.last().delayMs > 60_000)
            assertTrue(o.answer.isNotBlank())
        }
        assertTrue(ChancePicture.ANSWERS.all { it.length <= 16 })
    }

    @Test fun lifeLivesAndChanges() {
        val p = Pattern.LIFE.draw(0x00FF00, 64, 64)
        assertEquals(30, p.frames.size) // more does not fit in a preview
        val first = p.frames.first().rgb; val later = p.frames[20].rgb
        assertTrue(later.any { it == 0x00FF00 }) // fully lit once faded in
        assertTrue(!first.contentEquals(later))
    }

    @Test fun canvasDrawsInEachPlayersColour() {
        val g = Canvas(Random(1), false, 0)
        g.input(Input.Touch(1, 2, 0), 0); g.input(Input.Button(1, 4), 0); g.input(Input.Touch(5, 5, 1), 0)
        assertEquals(CANVAS_COLOURS[0], g.pixels[2 * 64 + 1]); assertEquals(Colours.WHITE, g.pixels[5 * 64 + 5])
    }

    @Test fun placeModeWaitsBetweenPixels() {
        val g = Canvas(Random(1), true, 0)
        g.input(Input.Touch(0, 0, 2), 0); g.input(Input.Touch(1, 0, 2), 100)
        assertEquals(0, g.pixels[1])
        g.tick(100); assertEquals(News.HOLD, g.feedback(2)!!.news)
        g.input(Input.Touch(1, 0, 2), Canvas.PLACE_MS)
        assertEquals(CANVAS_COLOURS[2], g.pixels[1])
    }

    @Test fun framesTravelWhole() {
        val f = IntArray(64 * 64) { it * 977 and 0xFFFFFF }
        val back = dev.vibribbonee.backpackart.party.PartyWire.decode(dev.vibribbonee.backpackart.party.PartyWire.encode(dev.vibribbonee.backpackart.party.PartyWire.News2.Frame(f)))
        assertTrue((back as dev.vibribbonee.backpackart.party.PartyWire.News2.Frame).rgb.contentEquals(f))
    }
}
