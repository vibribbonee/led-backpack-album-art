package dev.vibribbonee.backpackart.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawPadTest {
    @Test fun `a quick stroke has no gaps`() {
        val px = IntArray(64)
        stroke(px, 8, 8, 0, 0, 7, 7, 1, 9)
        assertEquals((0..7).map { it * 9 }, px.indices.filter { px[it] == 9 })
    }

    @Test fun `a wide brush is cut off at the edge`() {
        val px = IntArray(64)
        stroke(px, 8, 8, -3, 0, 12, 0, 4, 5) // rows -1 to 2
        assertEquals((0 until 24).toList(), px.indices.filter { px[it] == 5 })
    }
}
