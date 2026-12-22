package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZonesLayoutTest {
    private fun hits(cells: List<IntArray>, w: Int, h: Int): IntArray {
        val hit = IntArray(w * h)
        for ((x, y, cw, ch) in cells) for (j in 0 until ch) for (i in 0 until cw) hit[(y + j) * w + x + i]++
        return hit
    }

    @Test fun noLayoutOverlapsOrSpillsOff() {
        for (count in 2..4) for (layout in Zones.Layout.forCount(count)) assertTrue("no pixel in two cells", hits(Zones.cells(count, 64, 64, layout), 64, 64).all { it <= 1 })
    }

    @Test fun layoutsFillThePanelExceptAutoWithThree() {
        // AUTO with three leaves one quarter blank on purpose; everything else tiles the whole panel.
        for (count in 2..4) for (layout in Zones.Layout.forCount(count)) {
            if (layout == Zones.Layout.AUTO && count == 3) continue
            assertTrue("fills the panel", hits(Zones.cells(count, 64, 64, layout), 64, 64).all { it == 1 })
        }
    }

    @Test fun rowsAreStackedAndColumnsAreSideBySide() {
        val rows = Zones.cells(3, 64, 60, Zones.Layout.ROWS)
        assertEquals(listOf(0, 20, 40), rows.map { it[1] }) // three bands down the screen
        val cols = Zones.cells(3, 60, 64, Zones.Layout.COLUMNS)
        assertEquals(listOf(0, 20, 40), cols.map { it[0] }) // three bands across
    }

    @Test fun bigLeftIsOnlyOfferedForThree() {
        assertTrue(Zones.Layout.BIG_LEFT in Zones.Layout.forCount(3))
        assertTrue(Zones.Layout.BIG_LEFT !in Zones.Layout.forCount(2))
        assertTrue(Zones.Layout.BIG_LEFT !in Zones.Layout.forCount(4))
        val c = Zones.cells(3, 64, 64, Zones.Layout.BIG_LEFT)
        assertEquals(64, c[0][3]) // the big one is full height
    }
}
