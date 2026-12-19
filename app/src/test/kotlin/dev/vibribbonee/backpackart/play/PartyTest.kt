package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.image.Chance
import dev.vibribbonee.backpackart.image.ChancePicture
import dev.vibribbonee.backpackart.image.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun tileHopLocksAtTheThirdLanding() {
        val g = TileHop(Random(1), 2, 0)
        // Player 0 starts top left: hop right and back twice, so the corner is landed on three times.
        assertTrue(g.hop(0, TileHop.RIGHT)); g.hop(0, TileHop.LEFT); g.hop(0, TileHop.RIGHT); g.hop(0, TileHop.LEFT)
        assertEquals(3, g.level[0]); assertEquals(2, g.level[1])
        assertFalse(g.hop(0, TileHop.UP)) // the edge
        assertEquals(0, g.at[0])
    }

    @Test fun tileHopBlocksLockedTilesAndPlayers() {
        val g = TileHop(Random(1), 2, 0)
        g.hop(0, TileHop.RIGHT); g.hop(0, TileHop.LEFT); g.hop(0, TileHop.RIGHT); g.hop(0, TileHop.LEFT) // tile 0 locked, 0 stands on it
        // Bring player 1 along the top row towards it.
        repeat(TileHop.N - 3) { assertTrue(g.hop(1, TileHop.LEFT)) }
        assertEquals(2, g.at[1])
        g.hop(0, TileHop.DOWN) // 0 steps off its locked tile
        assertTrue(g.hop(1, TileHop.LEFT)); assertEquals(1, g.owner[1]) // tile 1 was 0's, now 1's
        assertTrue(g.hop(1, TileHop.LEFT)) // onto 0's locked tile: crossing is fine...
        assertEquals(0, g.owner[0]); assertEquals(3, g.level[0]) // ...but it stays 0's
        g.hop(1, TileHop.RIGHT)
        g.hop(0, TileHop.RIGHT) // 0 now stands just below player 1
        assertFalse("0 is standing there", g.hop(1, TileHop.DOWN))
    }

    @Test fun tileHopKeepsHoppingWhileHeld() {
        val g = TileHop(Random(1), 2, 0)
        g.input(Input.Tilt(-9f, 0f, 0), 0) // the stick held right
        var t = 0L
        repeat(20) { t += 70; g.tick(t) }
        assertTrue(g.at[0] % TileHop.N >= 5)
        g.input(Input.Tilt(0f, 0f, 0), t); val stop = g.at[0]
        repeat(10) { t += 70; g.tick(t) }
        assertEquals(stop, g.at[0])
        assertNull(g.result())
        g.tick(TileHop.GAME_MS + 1); assertEquals(0, g.result())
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
