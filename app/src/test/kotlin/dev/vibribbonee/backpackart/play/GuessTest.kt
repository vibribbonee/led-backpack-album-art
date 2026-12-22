package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.party.PartyWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GuessTest {
    private fun type(g: LiveGame, word: String, enter: Boolean = true) { word.forEach { g.input(Input.Button(0, it - 'A'), 0) }; if (enter) g.input(Input.Button(0, KEY_ENTER), 0) }

    @Test fun marksCountEachLetterOnce() {
        assertEquals(listOf(1, 1, 2, 1, 0), marks("APPLE".toList(), "PAPER".toList()).toList())
        assertEquals(listOf(0, 0, 0, 0, 2), marks("ABCDE".toList(), "EEXXE".toList()).toList()) // the exact E takes the only E
        assertEquals(listOf(1, 0, 0, 0, 0), marks("ABCDE".toList(), "EEXXX".toList()).toList()) // one E, marked once
    }

    @Test fun wordGuessWinsAndLoses() {
        val g = WordGuess(Random(1), 0)
        type(g, "ABC") // too short: nothing
        assertNull(g.result())
        g.input(Input.Button(0, KEY_BACK), 0); g.input(Input.Button(0, KEY_BACK), 0); g.input(Input.Button(0, KEY_BACK), 0)
        type(g, g.secret)
        assertEquals(News.WON, g.feedback(0)!!.news); assertEquals(-1, g.result())
        val k = g.keys(); assertTrue(g.secret.all { k[it - 'A'] != 0 })

        val h = WordGuess(Random(2), 0)
        val wrong = Words.FIVE.first { it != h.secret }
        repeat(WordGuess.ROWS) { type(h, wrong) }
        assertEquals(News.LOST, h.feedback(0)!!.news)
    }

    @Test fun wordsAreClean() {
        assertTrue(Words.FIVE.size > 400); assertTrue(Words.FIVE.all { it.length == 5 && it.all(Char::isLetter) })
        assertTrue(Words.LONG.all { it.length in 5..Hangman.MAX_LETTERS })
    }

    @Test fun hangmanWithAWordOfYourOwn() {
        val g = Hangman(Random(1), "Pi zza!")
        assertEquals("PIZZA", g.secret)
        type(g, "PIZA", enter = false)
        assertEquals(News.WON, g.feedback(0)!!.news)
        val l = Hangman(Random(1), "cat")
        type(l, "QWERYUIO", enter = false)
        assertEquals(News.LOST, l.feedback(0)!!.news)
        type(l, "C", enter = false); assertEquals(News.LOST, l.feedback(0)!!.news) // over is over
        assertEquals(Hangman.MAX_LETTERS >= Hangman(Random(3), "x").secret.length, true) // too short: the phone picks
    }

    @Test fun codeBreaker() {
        val g = CodeBreaker(Random(1))
        val code = (0..255).map { n -> List(4) { (n shr (2 * it)) and 3 } }
        // Try codes until it is found: at most eight goes, then it is over either way.
        var tries = 0
        for (c in code) { if (g.result() != null) break; c.forEach { g.input(Input.Button(0, it), 0) }; g.input(Input.Button(0, KEY_ENTER), 0); tries++ }
        assertEquals(-1, g.result()); assertTrue(tries <= CodeBreaker.TRIES)
    }

    @Test fun codeBreakerTakesBackAndWaitsForEnter() {
        val g = CodeBreaker(Random(1))
        repeat(5) { g.input(Input.Button(0, 1), 0) } // the fifth does not fit
        g.input(Input.Button(0, KEY_BACK), 0)
        g.input(Input.Button(0, KEY_ENTER), 0) // three is not a try
        assertEquals(0, g.feedback(0)!!.score)
        g.input(Input.Button(0, 2), 0); g.input(Input.Button(0, KEY_ENTER), 0)
        assertEquals(1, g.feedback(0)!!.score)
    }

    @Test fun playersTakeTurnsOnOneWord() {
        val g = WordGuess(Random(1), 0, players = 2)
        assertEquals(News.READY, g.feedback(0)!!.news); assertEquals(News.NONE, g.feedback(1)!!.news)
        val wrong = Words.FIVE.first { it != g.secret }
        type(g, wrong); assertEquals(News.READY, g.feedback(1)!!.news) // blue's go now
        type(g, g.secret)
        assertEquals(1, g.result()); assertEquals(News.WON, g.feedback(1)!!.news); assertEquals(News.LOST, g.feedback(0)!!.news)
        assertEquals(null, g.feedback(2))
    }

    @Test fun lookoutAddsTimeForAFind() {
        val g = Lookout(Random(1), emptyList(), 0)
        g.tick(1000)
        g.input(Input.Touch(0, 0).let { _ -> val (x, y) = g.where(); Input.Touch(x, y) }, 1000)
        assertEquals(1, g.found)
        val (x, y) = g.where(); g.input(Input.Touch((x + 36) % Lookout.W, (y + 60) % Lookout.H), 1000) // somewhere else
        assertEquals(1, g.found)
        g.tick(Lookout.START_MS + 10_000); assertEquals(-1, g.result())
        assertEquals(Lookout.W, g.phone().width)
    }

    @Test fun lookoutUsesYourPictures() {
        val mine = Face(IntArray(Face.SMALL * Face.SMALL) { 0x112233 }, IntArray(Face.BIG * Face.BIG) { 0x112233 })
        val g = Lookout(Random(1), listOf(mine, mine), 0)
        val s = Screen(); g.draw(s); val p = g.phone()
        assertTrue((0 until 64 * 64).any { s.pixels[it] == 0x112233 } || p.pixels.any { it == 0x112233 })
    }

    @Test fun colourHunt() {
        assertTrue(closeness(0xFF0000, 0xA01010) > 80) // a darker red still counts
        assertTrue(closeness(0xFF0000, 0x00FF00) < 30)
        val g = ColourHunt(Random(1), 2, 0)
        repeat(ColourHunt.ROUNDS) { r ->
            val t = r * 100_000L + 10
            g.tick(t); g.input(Input.Colour(0, 0x808080), t); g.input(Input.Colour(1, 0x808080), t)
            g.tick(t + 1); g.tick(t + ColourHunt.SHOW_MS + 2)
        }
        g.tick(10_000_000)
        assertTrue(g.result() != null)
        assertEquals(Input.Colour(2, 0x123456), PartyWire.input(PartyWire.input(Input.Colour(0, 0x123456))!!, 2))
    }

    @Test fun gameNightGivesStars() {
        val e = Evening(Random(1), Setup(seats = 2, tricky = false), 0, listOf(LiveGames.TUG_OF_WAR))
        assertEquals(Feedback(0), e.feedback(0))
        var t = 0L
        while (e.result() == null && t < 3_000_000) {
            e.tick(t)
            // Player 0 pulls hard, player 1 not at all.
            e.input(Input.Down(0), t); e.input(Input.Up(0), t + 1)
            t += 40
        }
        assertEquals(0, e.result()); assertEquals(Evening.STARS, e.stars[0])
    }

    @Test fun `later lookout levels swap places and blink, and the one to find still counts`() {
        val seen = mutableSetOf<Int>()
        for (seed in 1..40) {
            val g = Lookout(Random(seed), emptyList(), 0)
            g.skipTo(8)
            seen += g.pattern
            if (g.pattern == Lookout.SWAP) {
                val before = (0..40).map { t -> g.tick(t * 100L); g.where() }.toSet()
                assertTrue(before.size > 1) // it moved by trading places
            }
            val (x, y) = g.where(); g.input(Input.Touch(x, y), 5000)
            assertEquals(9, g.found)
        }
        assertTrue(Lookout.SWAP in seen && Lookout.BLINK in seen)
    }
}
