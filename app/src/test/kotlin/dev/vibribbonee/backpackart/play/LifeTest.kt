package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LifeTest {
    @Test fun aBlinkerBlinks() {
        val cells = BooleanArray(Life.W * Life.H)
        for (x in 10..12) cells[20 * Life.W + x] = true
        val next = Life.evolve(cells)
        assertTrue((19..21).all { next[it * Life.W + 11] }); assertEquals(3, next.count { it })
        assertTrue(Life.evolve(next).contentEquals(cells))
        // Nearly empty, the live board sows new life instead.
        val g = Life(Random(1), 0xFFFFFF, 0); g.cells.fill(false); g.step(); assertEquals(1, g.sown)
    }

    @Test fun itNeverStopsChanging() {
        val g = Life(Random(2), 0x20FF20, 0)
        val pictures = mutableSetOf<Int>()
        var t = 0L
        repeat(2000) { t += Life.STEP_MS; g.tick(t); pictures += g.cells.contentHashCode() }
        assertTrue("it keeps going", pictures.size > 1900)
        assertTrue(g.cells.count { it } > 30)
    }

    @Test fun biggerCells() {
        val g = Life(Random(4), 0xFFFFFF, 0, scale = 4)
        assertEquals(16, g.w); assertEquals(256, g.cells.size)
        g.cells.fill(false); g.cells[0] = true
        val s = Screen(); g.draw(s)
        assertEquals(16, s.pixels.count { it == 0xFFFFFF }) // one cell is 4 × 4 LEDs
        g.input(Input.Touch(63, 63), 0); assertTrue(g.cells[255] || g.cells.count { it } > 1)
        var t = 0L; repeat(300) { t += Life.STEP_MS; g.tick(t) }
        assertTrue(g.cells.count { it } > 0)
    }

    @Test fun aTapSows() {
        val g = Life(Random(3), 0xFFFFFF, 0)
        g.cells.fill(false)
        g.input(Input.Touch(32, 32), 0)
        assertTrue(g.cells.count { it } > 5)
        val s = Screen(); g.draw(s); assertTrue(s.pixels.any { it == 0xFFFFFF })
    }
}
