package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.party.PartyWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SeaBattleApartTest {
    private fun tap(g: SeaBattle, p: Int, x: Int, y: Int) = g.input(Input.Touch(x, y, p), 0)

    @Test fun eachOnTheirOwnPhone() {
        val g = SeaBattle(Random(3), vsPhone = false, now = 0, apart = true)
        assertNotNull(g.phone(1)); assertNull(g.phone(2))
        tap(g, 1, 5, SeaBattle.READY_Y + 2) // the friend is ready first, no passing
        assertEquals(SeaBattle.Phase.PLACING, g.phase)
        tap(g, 0, 5, SeaBattle.READY_Y + 2)
        assertEquals(SeaBattle.Phase.AIM, g.phase)
        tap(g, 1, 3, 3) // not their go
        assertTrue(g.shots[0].all { it == 0 })
        tap(g, 0, 3, 3)
        assertEquals(SeaBattle.Phase.RESULT, g.phase)
        g.tick(SeaBattle.SHOW_MS + 10)
        assertEquals(SeaBattle.Phase.AIM, g.phase); assertEquals(1, g.turn) // straight on, no hand-over
        // Each backpack shows its wearer's shots, never anyone's ships.
        val own = g.backpack(1)!!; val main = Screen(); g.draw(main)
        assertTrue(own.pixels.none { it == 0x8090A0 } && main.pixels.none { it == 0x8090A0 })
        assertTrue(own.pixels.contains(Colours.PLAYER[1]) && main.pixels.none { it == Colours.PLAYER[1] }) // the one whose go it is lights up
    }

    @Test fun picturesOfTheirOwnGoOverTheWire() {
        val phone = PartyWire.decode(PartyWire.encode(PartyWire.News2.Phone(2, 3, intArrayOf(1, 2, 3, 4, 5, 0xFFFFFF)))) as PartyWire.News2.Phone
        assertEquals(2, phone.width); assertEquals(0xFFFFFF, phone.rgb[5])
        assertNull(PartyWire.decode("P 2 3 AAAA")) // wrong size
        val own = PartyWire.decode(PartyWire.encode(PartyWire.News2.Own(IntArray(64 * 64) { 7 }))) as PartyWire.News2.Own
        assertEquals(7, own.rgb[4095])
    }
}
