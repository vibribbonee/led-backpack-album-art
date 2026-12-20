package dev.vibribbonee.backpackart.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawToolsTest {
    private fun lit(px: IntArray, w: Int) = px.indices.filter { px[it] != 0 }.map { it % w to it / w }.toSet()

    @Test fun mirrorDrawsFourCorners() {
        val px = IntArray(8 * 6)
        mirroredStroke(px, 8, 6, 1, 1, 1, 1, 1, 0xFF0000, acrossX = true, acrossY = true)
        assertEquals(setOf(1 to 1, 6 to 1, 1 to 4, 6 to 4), lit(px, 8))
    }

    @Test fun boxIsAnOutline() {
        val px = IntArray(6 * 6)
        box(px, 6, 6, 4, 4, 1, 1, 1, 0xFFFFFF)
        assertEquals(12, lit(px, 6).size) // a 4×4 outline
        assertEquals(0, px[2 * 6 + 2])
    }

    @Test fun flips() {
        val px = intArrayOf(1, 2, 3, 4, 5, 6) // 3 wide, 2 high
        assertEquals(listOf(3, 2, 1, 6, 5, 4), flipped(px, 3, 2, true).toList())
        assertEquals(listOf(4, 5, 6, 1, 2, 3), flipped(px, 3, 2, false).toList())
    }
}

class PasswordFileTest {
    @Test fun readsTheSixDigits() {
        assertEquals("123456", passwordIn("Backpack password: 123456\n"))
        assertEquals("000042", passwordIn("000042"))
        assertEquals(null, passwordIn("1234567"))
        assertEquals(null, passwordIn("no digits"))
    }
}
