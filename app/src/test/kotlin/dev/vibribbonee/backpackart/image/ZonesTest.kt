package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZonesTest {
    private fun solid(w: Int, h: Int, vararg colours: Int, ms: Int = 100) = PanelPicture(w, h, colours.map { c -> GifEncoder.Frame(IntArray(w * h) { c }, ms) })

    @Test fun pictureOnTopTextBelowEachInItsOwnTime() {
        val p = Zones.stack(solid(48, 48, 0xFF0000, 0x00FF00, ms = 300), solid(64, Zones.STRIP, 1, 2, 3, ms = 100), 64, 64)
        assertEquals(600, p.frames.sumOf { it.delayMs }) // the longer one goes round once
        assertEquals(6, p.frames.size) // every 100 ms something changes
        val f = p.frames[3].rgb
        assertEquals(0x00FF00, f[10 * 64 + 32]) // the picture's second frame by then
        assertEquals(1, f[60 * 64 + 5]) // the strip's first frame again
        assertEquals(0, f[10 * 64 + 2]) // beside the picture: dark
    }

    @Test fun twoStillsMakeOneStill() {
        val p = Zones.stack(solid(48, 48, 5), solid(64, Zones.STRIP, 7), 64, 64)
        assertEquals(1, p.frames.size)
        assertTrue(p.frames[0].rgb[63 * 64] == 7)
    }

    @Test fun aBackgroundFillsOnlyTheDark() {
        val p = TextPicture.behind(PanelPicture(2, 1, listOf(GifEncoder.Frame(intArrayOf(0, 0xFFFFFF), 100))), 0x001048)
        assertEquals(0x001048, p.frames[0].rgb[0]); assertEquals(0xFFFFFF, p.frames[0].rgb[1])
    }
}
