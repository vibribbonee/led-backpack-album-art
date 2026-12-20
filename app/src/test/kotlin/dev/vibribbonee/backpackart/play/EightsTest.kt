package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.party.PartyWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EightsTest {
    @Test fun dealsAndFollowsTheRules() {
        val g = Eights(Random(1), 2, 0, passAround = false)
        assertEquals(Eights.START, g.hands[0].size); assertEquals(Eights.START, g.hands[1].size)
        assertTrue(cardNumber(g.top) != 8)
        val h = g.hand(0)!!
        assertTrue(h.myTurn)
        assertEquals(h.cards.map(g::canPlay), h.playable)
        assertFalse(g.hand(1)!!.myTurn)
        assertTrue(g.hand(1)!!.playable.none { it }) // not your go: nothing to play
        // Player 1 cannot play out of turn.
        val before = g.hands[1].size; g.input(Input.Button(1, 0), 0); assertEquals(before, g.hands[1].size)
    }

    @Test fun botsPlayAGameToTheEnd() {
        val g = Eights(Random(7), 1, 3, passAround = false)
        var t = 0L
        while (g.result() == null && t < 10_000_000) {
            g.tick(t)
            if (g.turn == 0) {
                val h = g.hand(0)!!
                when {
                    h.choosing -> g.input(Input.Button(0, Eights.CHOOSE), t)
                    h.playable.any { it } -> g.input(Input.Button(0, h.playable.indexOf(true)), t)
                    else -> g.input(Input.Button(0, Eights.DRAW), t)
                }
            }
            t += 500
        }
        assertNotNull(g.result())
        assertTrue(g.hands[g.result()!!].isEmpty())
    }

    @Test fun anEightAsksForAColour() {
        val g = Eights(Random(3), 2, 0, passAround = false)
        g.hands[0].add(0, 8) // a red 8, first in the hand
        g.input(Input.Button(0, 0), 0)
        assertTrue(g.hand(0)!!.choosing)
        g.input(Input.Button(0, Eights.CHOOSE + 2), 0)
        assertEquals(2, g.colour); assertEquals(1, g.turn)
    }

    @Test fun aZeroTurnsTheOrderRound() {
        val g = Eights(Random(3), 3, 0, passAround = false)
        g.hands[0].add(0, g.colour * 10) // a 0 in the colour to match
        g.input(Input.Button(0, 0), 0)
        assertEquals(2, g.turn) // back the other way: the last player is next
        assertEquals("⇄", cardSign(0)); assertEquals("+2", cardSign(12)); assertEquals("7", cardSign(37))
        assertEquals(g.top, g.hand(2)!!.top)
    }

    @Test fun aSharedPhoneHidesHandsBetweenGoes() {
        val g = Eights(Random(1), 3, 0, passAround = true)
        assertFalse(g.hand(0)!!.shown); assertNull(g.hand(1))
        g.input(Input.Button(0, 0), 0) // a tap before showing plays nothing
        assertEquals(Eights.START, g.hands[0].size)
        g.input(Input.Button(0, Eights.SHOW), 0)
        assertTrue(g.hand(0)!!.shown); assertEquals(g.hands[0], g.hand(0)!!.cards)
    }

    @Test fun handsTravelOverTheWire() {
        val h = Hand(listOf(3, 18, 27), listOf(true, false, true), true, false, 2, true)
        assertEquals(PartyWire.News2.Cards(h), PartyWire.decode(PartyWire.encode(PartyWire.News2.Cards(h))))
        assertEquals(PartyWire.News2.Cards(null), PartyWire.decode(PartyWire.encode(PartyWire.News2.Cards(null))))
        val empty = Hand(emptyList(), emptyList(), false, false, 1, false)
        assertEquals(PartyWire.News2.Cards(empty), PartyWire.decode(PartyWire.encode(PartyWire.News2.Cards(empty))))
    }

    @Test fun setupPicksPlayers() {
        val solo = LiveGames.EIGHTS.make(Random(1), Setup(vsPhone = true, seats = 3), 0) as Eights
        assertEquals(3, solo.players); assertFalse(solo.passAround)
        val shared = LiveGames.EIGHTS.make(Random(1), Setup(vsPhone = false, seats = 4), 0) as Eights
        assertEquals(4, shared.players); assertTrue(shared.passAround)
        val party = LiveGames.EIGHTS.make(Random(1), Setup(vsPhone = false, players = 3), 0) as Eights
        assertEquals(3, party.players); assertFalse(party.passAround)
    }
}
