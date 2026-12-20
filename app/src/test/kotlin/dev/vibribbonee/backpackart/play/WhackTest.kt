package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.image.Chance
import dev.vibribbonee.backpackart.image.ChancePicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WhackTest {
    @Test fun theFirstTapGetsTheMole() {
        val g = Whack(Random(1), 2, 0)
        var t = 0L
        var got = false
        // Both tap every hole as moles come; someone scores and the game ends after a minute.
        while (t <= Whack.GAME_MS + 100) {
            g.tick(t)
            for (h in 0 until 9) { val c = LiveGames.WHACK.grid!!.centre(h % 3, h / 3); g.input(c.copy(player = (t / 100 % 2).toInt()), t) }
            if (g.score.sum() > 0) got = true
            t += 50
        }
        assertTrue(got)
        assertTrue(g.result() != null)
        assertEquals(null, g.feedback(2))
    }

    @Test fun theWheelLandsOnAChoice() {
        val o = ChancePicture.roll(Chance.WHEEL, Random(4), choices = listOf(" pizza", "", "tacos", "sushi"))
        assertTrue(o.answer in listOf("PIZZA", "TACOS", "SUSHI"))
        assertTrue(o.picture.frames.size > 20)
        assertTrue(ChancePicture.roll(Chance.WHEEL, Random(4)).answer.toInt() in 1..6) // none given: 1 to 6
    }

    @Test fun aMirrorShowsTheOtherPicture() {
        val g = LiveGames.MIRROR.make(Random(1), Setup(intro = false), 0)
        val s = Screen(); g.draw(s); assertTrue(s.pixels.all { it == 0 }) // nothing yet
        MirrorSource.frame = IntArray(64 * 64) { 0x123456 }
        g.draw(s); assertEquals(0x123456, s.pixels[100])
        MirrorSource.frame = null
    }
}
