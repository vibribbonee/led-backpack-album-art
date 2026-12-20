package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Test

class ZonesGridTest {
    private fun solid(w: Int, h: Int, c: Int, frames: Int = 1) = PanelPicture(w, h, List(frames) { GifEncoder.Frame(IntArray(w * h) { c }, if (frames > 1) 100 else 0) })

    @Test fun fourQuarters() {
        val g = Zones.grid(listOf(solid(32, 32, 1), solid(32, 32, 2), solid(32, 32, 3), solid(32, 32, 4)), 64, 64)
        val f = g.frames[0].rgb
        assertEquals(listOf(1, 2, 3, 4), listOf(f[0], f[63], f[63 * 64], f[63 * 64 + 63]))
    }

    @Test fun sideBySideKeepsTheMovingOne() {
        val g = Zones.grid(listOf(solid(32, 64, 1, frames = 3), solid(32, 64, 2)), 64, 64)
        assertEquals(3, g.frames.size)
        assertEquals(2, g.frames[0].rgb[63])
    }
}
