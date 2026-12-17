package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LoopFinderTest {
    private fun frames(n: Int, value: (Int) -> Int) = List(n) { i -> GifEncoder.Frame(IntArray(100) { value(i).coerceIn(0, 255) * 0x10101 }, 125) }
    private fun grey(f: GifEncoder.Frame) = f.rgb[0] and 255
    private fun jump(l: List<GifEncoder.Frame>) = abs(grey(l.last()) - grey(l.first()))

    @Test fun `finds a repeat inside a longer video`() {
        val pattern = { i: Int -> abs(i % 30 - 15) * 10 } // up and down every 30 frames
        val out = LoopFinder.shorten(frames(120, pattern), 20, 40)
        assertEquals(30, out.size)
        assertTrue(jump(out) <= 10)
    }

    @Test fun `blends the ends when nothing repeats`() {
        val out = LoopFinder.shorten(frames(100) { it * 2 }, 20, 40)
        val steps = out.indices.map { abs(grey(out[it]) - grey(out[(it + 1) % out.size])) }
        assertTrue("largest step ${steps.max()}", steps.max() <= 20)
    }

    @Test fun `short animations stay whole`() {
        val all = frames(30) { it }
        assertTrue(LoopFinder.shorten(all, 20, 40) === all)
    }
}
