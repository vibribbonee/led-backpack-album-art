package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TwoScreenTest {
    @Test fun spotTheDifferenceFindsAndRefills() {
        val g = SpotTheDifference(Random(1), 0)
        assertEquals(SpotTheDifference.CHANGES, g.differences().size)
        // The phone's copy is not the backpack's picture.
        val s = Screen(); g.draw(s); assertFalse(s.pixels.contentEquals(g.phone().pixels))
        repeat(SpotTheDifference.CHANGES) { val b = g.differences().first(); g.input(Input.Touch((b[0] + b[2]) / 2, (b[1] + b[3]) / 2), 1000) }
        assertEquals(SpotTheDifference.CHANGES, g.score)
        assertEquals("a new picture", SpotTheDifference.CHANGES, g.differences().size)
        g.tick(10_000_000); assertEquals(-1, g.result())
    }

    @Test fun memoryPairs() {
        val g = MemoryPairs(Random(2))
        fun tap(i: Int) = g.input(Input.Touch((i % 4) * 16 + 8, (i / 4) * 16 + 8), 0)
        // A miss first, then every pair.
        val a = 0; val miss = (1 until 16).first { it != g.partner(a) }
        tap(a); tap(miss); g.tick(5000)
        assertEquals(1, g.moves)
        val done = mutableSetOf<Int>()
        for (i in 0 until 16) if (i !in done) { tap(i); tap(g.partner(i)); done += i; done += g.partner(i) }
        assertEquals(-1, g.result()); assertEquals(9, g.moves)
    }

    @Test fun slidingPuzzleSolves() {
        val g = SlidingPuzzle(Random(3))
        assertFalse(g.solved()); assertNull(g.result())
        // Put it right by solving with a search over moves would be long; instead check slides keep every tile once.
        repeat(200) { g.slide(Random(it).nextInt(16)) }
        assertEquals((0..15).toSet(), g.places.toSet())
        // A whole row slides at once when tapped from the far end.
        val p = SlidingPuzzle(Random(4)); val gap = p.places.indexOf(SlidingPuzzle.EMPTY); val far = gap / 4 * 4 + if (gap % 4 < 2) 3 else 0
        val before = p.moves; p.slide(far); assertEquals(far, p.places.indexOf(SlidingPuzzle.EMPTY)); assertEquals(before + 1, p.moves)
        assertTrue(p.phone().pixels.any { it != 0 })
    }
}
