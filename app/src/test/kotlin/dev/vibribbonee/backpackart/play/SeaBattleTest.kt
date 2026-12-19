package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SeaBattleTest {
    private val n = SeaBattle.N

    @Test fun fleetsAreWholeAndApart() {
        repeat(20) { seed ->
            val g = SeaBattle(Random(seed), vsPhone = false, now = 0)
            for (p in 0..1) {
                val sea = g.fleet[p]
                for ((i, len) in SeaBattle.SHIPS.withIndex()) assertEquals(len, sea.count { it == i + 1 })
                // No two ships touch, not even at a corner.
                for (c in sea.indices) if (sea[c] != 0) for (dy in -1..1) for (dx in -1..1) {
                    val x = c % n + dx; val y = c / n + dy
                    if (x in 0 until n && y in 0 until n) assertTrue(sea[y * n + x] == 0 || sea[y * n + x] == sea[c])
                }
            }
        }
    }

    private fun SeaBattle.tap(x: Int, y: Int, t: Long) = input(Input.Touch(x, y), t)
    private fun SeaBattle.ready(t: Long) = tap(5, SeaBattle.READY_Y + 2, t)
    private fun SeaBattle.shoot(c: Int, t: Long) = tap(c % n * SeaBattle.CELL + 2, c / n * SeaBattle.CELL + 2, t)

    @Test fun passAroundHandsOverBetweenEveryStep() {
        val g = SeaBattle(Random(1), vsPhone = false, now = 0)
        g.ready(0)
        assertEquals(SeaBattle.Phase.PASS, g.phase); assertEquals(1, g.turn) // blue places next
        g.tap(30, 30, 10); assertEquals(SeaBattle.Phase.PLACING, g.phase)
        g.ready(20); assertEquals(SeaBattle.Phase.PASS, g.phase); assertEquals(0, g.turn)
        g.tap(30, 30, 30); assertEquals(SeaBattle.Phase.AIM, g.phase)
        val water = g.fleet[1].indexOfFirst { it == 0 }
        g.shoot(water, 40)
        assertEquals(SeaBattle.MISS, g.shots[1][water]); assertEquals(SeaBattle.Phase.RESULT, g.phase)
        g.tick(40 + SeaBattle.SHOW_MS)
        assertEquals(SeaBattle.Phase.PASS, g.phase); assertEquals(1, g.turn)
    }

    @Test fun sinkingEveryShipWins() {
        val g = SeaBattle(Random(2), vsPhone = false, now = 0)
        g.ready(0); g.tap(1, 1, 0); g.ready(0); g.tap(1, 1, 0)
        var t = 0L
        val ships = g.fleet[1].indices.filter { g.fleet[1][it] != 0 }
        for (c in ships) {
            assertNull(g.result())
            assertTrue(g.fire(c))
            t += SeaBattle.SHOW_MS; g.tick(t)
            if (g.phase == SeaBattle.Phase.OVER) break
            // Blue's go: hand over, miss, hand back.
            g.tap(1, 1, t); g.fire(g.shots[0].indices.first { g.shots[0][it] == 0 && g.fleet[0][it] == 0 }); t += SeaBattle.SHOW_MS; g.tick(t); g.tap(1, 1, t)
        }
        assertEquals(0, g.result())
        assertTrue(g.allSunk(1))
    }

    @Test fun thePhoneFinishesWhatItHits() {
        val g = SeaBattle(Random(3), vsPhone = true, now = 0)
        g.ready(0)
        assertEquals(SeaBattle.Phase.AIM, g.phase); assertEquals(0, g.turn)
        // Give the phone a hit on red's ship of 5, then see it shoot next to it.
        val five = g.fleet[0].indices.filter { g.fleet[0][it] == 1 }
        g.shots[0][five[2]] = SeaBattle.HIT
        val next = g.aim()
        assertTrue(next in listOf(five[2] - 1, five[2] + 1, five[2] - n, five[2] + n))
        // Two in a row: it keeps to the line.
        g.shots[0][five[1]] = SeaBattle.HIT
        assertTrue(g.aim() in listOf(five[0], five[3]))
    }

    @Test fun thePhoneTakesItsTurn() {
        val g = SeaBattle(Random(4), vsPhone = true, now = 0)
        g.ready(0)
        g.shoot(0, 0)
        g.tick(SeaBattle.SHOW_MS); assertEquals(1, g.turn)
        g.tap(5, 5, SeaBattle.SHOW_MS) // the person cannot shoot for the phone
        assertEquals(0, g.shots[1].count { it != 0 } - 1)
        g.tick(SeaBattle.SHOW_MS + SeaBattle.THINK_MS)
        assertEquals(1, g.shots[0].count { it != 0 })
        g.tick(2 * SeaBattle.SHOW_MS + SeaBattle.THINK_MS); assertEquals(0, g.turn)
        assertFalse(g.fire(0)) // already shot there
    }

    @Test fun theBackpackNeverShowsHiddenShips() {
        val g = SeaBattle(Random(5), vsPhone = true, now = 0)
        g.ready(0)
        val s = Screen(); g.draw(s)
        assertTrue(s.pixels.none { it == 0x8090A0 })
    }
}
